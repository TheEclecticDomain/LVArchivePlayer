package theeclecticdomain.lvarchiveplayer.util

import android.content.Context
import android.util.Log
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Central place for surfacing recoverable playback/download failures.
 *
 * User-facing signal: SnackbarManager.
 * Diagnostic signal: AppPrefs.lastError + Logcat.
 */
object AppErrorReporter {
    private const val TAG = "LVArchivePlayer"

    fun report(
        context: Context,
        userMessage: String,
        technicalMessage: String? = null,
        throwable: Throwable? = null,
        showSnackbar: Boolean = true
    ) {
        val appContext = context.applicationContext
        val diagnostic = buildString {
            append(timestamp())
            append('\n')
            append(userMessage.trim().ifBlank { "Unknown app error" })
            val tech = technicalMessage?.trim().orEmpty()
            if (tech.isNotBlank()) {
                append('\n')
                append(tech)
            }
            if (throwable != null) {
                append('\n')
                append(throwable.javaClass.name)
                val msg = throwable.message
                if (!msg.isNullOrBlank()) {
                    append(": ")
                    append(msg)
                }
            }
        }

        AppPrefs.setLastError(appContext, diagnostic)
        Log.w(TAG, diagnostic, throwable)
        if (showSnackbar) {
            SnackbarManager.show(userMessage.trim().ifBlank { "Something went wrong" })
        }
    }

    private fun timestamp(): String = SimpleDateFormat(
        "yyyy-MM-dd HH:mm:ss",
        Locale.US
    ).format(Date())
}
