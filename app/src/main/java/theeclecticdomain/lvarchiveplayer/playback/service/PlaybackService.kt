package theeclecticdomain.lvarchiveplayer.playback.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.ui.PlayerNotificationManager
import theeclecticdomain.lvarchiveplayer.R
import theeclecticdomain.lvarchiveplayer.core.MainActivity

/**
 * Foreground playback service.
 *
 * Why this exists:
 * - On Android 14/15 (targetSdk 34/35), starting a foreground service requires calling
 *   startForeground() quickly, *and* declaring a foregroundServiceType + permission.
 * - Media3's session notifications are great, but they may not post fast enough during
 *   heavy work (downloads, parsing), which causes: ForegroundServiceDidNotStartInTimeException.
 *
 * Fix:
 * - We immediately post a lightweight "Preparing playback" notification in onCreate().
 * - We then attach Media3's PlayerNotificationManager for a proper media-style notification.
 */
class PlaybackService : MediaSessionService() {

    companion object {
        private const val NOTIF_CHANNEL_ID = "playback"
        private const val NOTIF_CHANNEL_NAME = "Playback"
        private const val NOTIF_ID = 2001

        const val ACTION_TOGGLE = "theeclecticdomain.lvarchiveplayer.action.TOGGLE"
        const val ACTION_STOP = "theeclecticdomain.lvarchiveplayer.action.STOP"
        const val ACTION_NEXT = "theeclecticdomain.lvarchiveplayer.action.NEXT"
        const val ACTION_PREV = "theeclecticdomain.lvarchiveplayer.action.PREV"
    }

    private lateinit var mediaSession: MediaSession
    private var notifMgr: PlayerNotificationManager? = null
    private val player: Player
        get() = PlayerHolder.get(this)

    override fun onCreate() {
        super.onCreate()

        ensureNotificationChannel()

        // IMPORTANT: Call startForeground quickly.
        // Post a tiny notification immediately so Android doesn't kill us.
        startForegroundCompat(
            NOTIF_ID,
            buildPreparingNotification()
        )

        mediaSession = MediaSession.Builder(this, player)
            .setId("lvarchiveplayer")
            .build()

        // Upgrade from the placeholder notification to a proper media playback notification.
        initPlayerNotification()

        // If the player already has an item, refresh the notification right away.
        notifMgr?.invalidate()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> {
                if (player.isPlaying) player.pause() else player.play()
                notifMgr?.invalidate()
            }
            ACTION_STOP -> {
                player.pause()
                stopSelf()
            }
            ACTION_NEXT -> {
                if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                notifMgr?.invalidate()
            }
            ACTION_PREV -> {
                if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                notifMgr?.invalidate()
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        // Detach notification manager first
        notifMgr?.setPlayer(null)
        notifMgr = null

        // Release session
        try {
            mediaSession.release()
        } catch (_: Throwable) {
        }

        // DO NOT release PlayerHolder here; PlayerController manages lifetime.
        stopForegroundCompat(removeNotification = true)

        super.onDestroy()
    }

    private fun initPlayerNotification() {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = androidx.core.app.TaskStackBuilder.create(this)
            .addNextIntentWithParentStack(openAppIntent)
            .getPendingIntent(
                0,
                (if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0) or
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )

        val descriptionAdapter = object : PlayerNotificationManager.MediaDescriptionAdapter {
            override fun getCurrentContentTitle(player: Player): CharSequence {
                val item = player.currentMediaItem
                return item?.mediaMetadata?.title ?: "LV Archive Player"
            }

            override fun createCurrentContentIntent(player: Player) = contentPendingIntent

            override fun getCurrentContentText(player: Player): CharSequence? {
                val item = player.currentMediaItem
                return item?.mediaMetadata?.artist
            }

            override fun getCurrentLargeIcon(
                player: Player,
                callback: PlayerNotificationManager.BitmapCallback
            ) = null // Covers are already shown in UI; keep notification lightweight.
        }

        val listener = object : PlayerNotificationManager.NotificationListener {
            override fun onNotificationPosted(notificationId: Int, notification: Notification, ongoing: Boolean) {
                // When playback is ongoing, we must be a foreground service.
                if (ongoing) {
                    startForegroundCompat(notificationId, notification)
                } else {
                    // When not playing, we can drop foreground but keep the notification.
                    stopForegroundCompat(removeNotification = false)
                }
            }

            override fun onNotificationCancelled(notificationId: Int, dismissedByUser: Boolean) {
                // User swiped it away -> stop playback.
                player.pause()
                stopSelf()
            }
        }

        // Media3 configures the notification small-icon on the Builder.
        val manager = PlayerNotificationManager.Builder(this, NOTIF_ID, NOTIF_CHANNEL_ID)
            .setMediaDescriptionAdapter(descriptionAdapter)
            .setNotificationListener(listener)
            // Use a proper monochrome status-bar icon (launcher icons are not recommended here).
            .setSmallIconResourceId(R.drawable.ic_stat_play)
            .build()
        manager.setUseNextAction(true)
        manager.setUsePreviousAction(true)
        manager.setUseFastForwardAction(false)
        manager.setUseRewindAction(false)

        // Tie the notification to the Media3 MediaSession so lockscreen / BT / media buttons work.
        manager.setMediaSessionToken(mediaSession.platformToken)

        manager.setPlayer(player)

        // Keep a reference so we can invalidate on state changes.
        notifMgr = manager

        // Update as playback changes.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                notifMgr?.invalidate()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                notifMgr?.invalidate()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                notifMgr?.invalidate()
            }
        })
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(NOTIF_CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    NOTIF_CHANNEL_ID,
                    NOTIF_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Playback controls"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildPreparingNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = androidx.core.app.TaskStackBuilder.create(this)
            .addNextIntentWithParentStack(openIntent)
            .getPendingIntent(
                1,
                (if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0) or
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )

        return NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_play)
            .setContentTitle("Preparing playback")
            .setContentText("Loading…")
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            @Suppress("DEPRECATION")
            startForeground(id, notification)
        }
    }

    private fun stopForegroundCompat(removeNotification: Boolean) {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(removeNotification)
        }
    }
}
