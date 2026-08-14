package theeclecticdomain.lvarchiveplayer.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import theeclecticdomain.lvarchiveplayer.core.AppMode
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Dynamic Mosaic Background
 *
 * - When a book plays, we cache its cover art (as a small, square thumbnail) into a dedicated cache folder.
 * - We then build a single "mosaic" bitmap from the cached covers and render it as a repeating tile.
 * - Rendering cost stays low: UI draws ONE repeating shader + blur + a scrim overlay.
 */
object MosaicArtCache {
    private fun dirName(mode: AppMode): String = when (mode) {
        AppMode.AUDIOBOOKS -> "mosaic_covers_audio"
        AppMode.BOOKS -> "mosaic_covers_books"
    }
    private const val SIG_FILE = "mosaic.sig"
    private const val MOSAIC_FILE = "mosaic.webp"

    // Keep more thumbnails than the visible grid so the mosaic remembers a larger
    // library history and does not constantly lose older tiles.
    private const val MAX_COVERS = 240

    // Saved cover thumbnail size (disk). Kept small for IO + memory.
    private const val THUMB_SIZE = 256

    // Tile size used inside the mosaic grid.
    // Smaller tiles = more covers visible at once.
    const val TILE_BASE_PX = 160

    // 20 x 4 = 80 slots.
    // Wider grid ensures the mosaic extends past the screen horizontally so the
    // screensaver-style bounce reveals additional thumbnails.
    private const val COLS = 10
    private const val ROWS = 8
    private const val MOSAIC_W = TILE_BASE_PX * COLS
    private const val MOSAIC_H = TILE_BASE_PX * ROWS

    private val mutex = Mutex()
    private var imageLoader: ImageLoader? = null

    private val _versionAudio = MutableStateFlow(0)
    private val _versionBooks = MutableStateFlow(0)

    fun version(mode: AppMode): StateFlow<Int> = when (mode) {
        AppMode.AUDIOBOOKS -> _versionAudio
        AppMode.BOOKS -> _versionBooks
    }

    private fun bump(mode: AppMode) {
        val flow = when (mode) {
            AppMode.AUDIOBOOKS -> _versionAudio
            AppMode.BOOKS -> _versionBooks
        }
        flow.value = flow.value + 1
    }

    private fun persistentRoot(context: Context): File =
        File(context.filesDir, "mosaic_art").apply { mkdirs() }

    private fun legacyCoversDir(context: Context, mode: AppMode): File =
        File(context.cacheDir, dirName(mode))

    private fun coversDir(context: Context, mode: AppMode): File {
        val dir = File(persistentRoot(context), dirName(mode)).apply { mkdirs() }
        migrateLegacyCache(context, mode, dir)
        return dir
    }

    private fun migrateLegacyCache(context: Context, mode: AppMode, destDir: File) {
        val legacy = legacyCoversDir(context, mode)
        if (!legacy.exists() || !legacy.isDirectory) return
        try {
            legacy.listFiles()?.forEach { src ->
                if (!src.isFile) return@forEach
                val name = src.name
                if (name.endsWith(".tmp") || name == SIG_FILE) return@forEach
                if (!(name.endsWith(".webp") || name.endsWith(".jpg"))) return@forEach
                val dst = File(destDir, name)
                if (!dst.exists() && src.length() > 0L) {
                    try {
                        src.copyTo(dst, overwrite = false)
                        dst.setLastModified(src.lastModified())
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun sigFile(context: Context, mode: AppMode): File =
        File(coversDir(context, mode), SIG_FILE)

    private fun mosaicFile(context: Context, mode: AppMode): File =
        File(coversDir(context, mode), MOSAIC_FILE)

    fun clear(context: Context, mode: AppMode) {
        try {
            coversDir(context, mode).listFiles()?.forEach { it.delete() }
            legacyCoversDir(context, mode).listFiles()?.forEach { it.delete() }
        } catch (_: Throwable) {
        }
        bump(mode)
    }

    private fun loader(context: Context): ImageLoader {
        // Coil performs best with a single shared ImageLoader.
        // Keep it process-wide and use applicationContext to avoid leaks.
        return imageLoader ?: synchronized(this) {
            imageLoader ?: ImageLoader.Builder(context.applicationContext).build().also { imageLoader = it }
        }
    }

    private fun sha1(s: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val bytes = md.digest(s.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun listCoverFiles(context: Context, mode: AppMode): List<File> {
        val d = coversDir(context, mode)
        return (d.listFiles() ?: emptyArray())
            .filter {
                it.isFile &&
                    !it.name.endsWith(".tmp") &&
                    it.name != MOSAIC_FILE &&
                    it.name != SIG_FILE &&
                    (it.name.endsWith(".webp") || it.name.endsWith(".jpg"))
            }
            .sortedByDescending { it.lastModified() }
    }

    private fun writeSig(context: Context, mode: AppMode, sig: String) {
        try {
            sigFile(context, mode).writeText(sig)
        } catch (_: Throwable) {
        }
    }

    private fun readSig(context: Context, mode: AppMode): String {
        return try {
            sigFile(context, mode).takeIf { it.exists() }?.readText()?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun computeSig(files: List<File>): String {
        if (files.isEmpty()) return ""
        // Use filenames only so simply "touching" an existing cover (LRU) doesn't force
        // a mosaic rebuild. The mosaic rebuilds when the set of cached covers changes.
        // Include layout constants so app updates that change the mosaic grid force a rebuild.
        val layout = "v4_persistent_no_touch:$TILE_BASE_PX:$COLS:$ROWS:$MAX_COVERS"
        return (layout + "|" + files.map { "${it.name}:${it.length()}" }.sorted().joinToString("|")).hashCode().toString()
    }

    /**
     * Cache cover art for a book.
     * Safe to call frequently; it is de-duplicated PER BOOK (bookId) and fast when already cached.
     */
    suspend fun cacheCoverIfNeeded(context: Context, mode: AppMode, bookId: String, coverUrl: String?) {
        val url = (coverUrl ?: "").trim()
        if (url.isBlank()) return
        val id = bookId.trim()
        if (id.isBlank()) return

        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    val appCtx = context.applicationContext
                    // One cached thumbnail per book.
                    val bookKey = sha1(id)
                    val outFile = File(coversDir(context, mode), "book_$bookKey.webp")
                    if (outFile.exists()) {
                        if (outFile.length() > 128L && isUsableImage(outFile)) {
                            // Touch to keep it fresh (LRU), but do not rebuild the mosaic
                            // merely because the same book was opened again.
                            outFile.setLastModified(System.currentTimeMillis())
                            return@withLock
                        } else {
                            try { outFile.delete() } catch (_: Throwable) {}
                        }
                    }

                    val req = ImageRequest.Builder(appCtx)
                        .data(url)
                        .allowHardware(false)
                        .size(THUMB_SIZE)
                        .build()

                    val result = loader(context).execute(req)
                    if (result !is SuccessResult) return@withLock
                    val drawable = result.drawable
                    val bmp = (drawable as? BitmapDrawable)?.bitmap ?: return@withLock

                    // Center-crop to square and downscale to THUMB_SIZE.
                    val square = centerCropSquare(bmp)
                    val scaled = if (square.width != THUMB_SIZE) {
                        Bitmap.createScaledBitmap(square, THUMB_SIZE, THUMB_SIZE, true)
                    } else square

                    // Save as WEBP using a temporary file, then atomically replace.
                    // This prevents crashes/interruptions from leaving corrupt zero-byte
                    // thumbnails that later make the mosaic appear to lose tiles.
                    val tmp = File(outFile.parentFile, outFile.name + ".tmp")
                    try { tmp.delete() } catch (_: Throwable) {}
                    FileOutputStream(tmp).use { fos ->
                        val ok = if (Build.VERSION.SDK_INT >= 30) {
                            scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, fos)
                        } else {
                            // WEBP (legacy) is supported on API 26-29.
                            @Suppress("DEPRECATION")
                            scaled.compress(Bitmap.CompressFormat.WEBP, 80, fos)
                        }
                        if (!ok) throw IllegalStateException("thumbnail compress failed")
                    }
                    if (tmp.length() <= 128L || !isUsableImage(tmp)) {
                        try { tmp.delete() } catch (_: Throwable) {}
                        return@withLock
                    }
                    try { outFile.delete() } catch (_: Throwable) {}
                    if (!tmp.renameTo(outFile)) {
                        tmp.copyTo(outFile, overwrite = true)
                        tmp.delete()
                    }
                    outFile.setLastModified(System.currentTimeMillis())

                    // LRU cap. This now keeps a much deeper persistent history than
                    // the displayed grid so the mosaic does not churn constantly.
                    val all = listCoverFiles(context, mode)
                    if (all.size > MAX_COVERS) {
                        all.drop(MAX_COVERS).forEach { f ->
                            try { f.delete() } catch (_: Throwable) {}
                        }
                    }

                    // A new cover was added; rebuild mosaic next time it is requested.
                    bump(mode)
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** Ensure mosaic.webp exists and matches the current cached covers. */
    suspend fun ensureMosaic(context: Context, mode: AppMode) {
        mutex.withLock {
            val files = listCoverFiles(context, mode)
            if (files.isEmpty()) {
                // If Android or the user cleared old cache storage, keep the last
                // generated mosaic image if it still exists. The real thumbnails now
                // live under filesDir, so this should be rare, but preserving the last
                // good mosaic is safer than blanking the background immediately.
                if (mosaicFile(context, mode).exists()) return
                return
            }

            val sig = computeSig(files)
            val existingSig = readSig(context, mode)
            val out = mosaicFile(context, mode)
            if (out.exists() && existingSig == sig) return

            buildMosaic(context, mode, files, sig)
        }
    }

    private fun buildMosaic(context: Context, mode: AppMode, files: List<File>, sig: String) {
        val target = COLS * ROWS
        val rnd = Random(sig.hashCode())
        val usableFiles = files.filter { it.length() > 128L && isUsableImage(it) }.ifEmpty { files }
        val picks = buildNonTouchingPicks(usableFiles, rnd)

        val outBmp = Bitmap.createBitmap(MOSAIC_W, MOSAIC_H, Bitmap.Config.RGB_565)
        val canvas = Canvas(outBmp)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        for (idx in 0 until target) {
            val f = picks.getOrNull(idx) ?: continue
            val bmp = decodeSmallBitmap(f, TILE_BASE_PX)
            if (bmp != null) {
                val square = centerCropSquare(bmp)
                val scaled = if (square.width != TILE_BASE_PX) {
                    Bitmap.createScaledBitmap(square, TILE_BASE_PX, TILE_BASE_PX, true)
                } else square

                val col = idx % COLS
                val row = idx / COLS
                val left = col * TILE_BASE_PX
                val top = row * TILE_BASE_PX
                val dst = Rect(left, top, left + TILE_BASE_PX, top + TILE_BASE_PX)
                canvas.drawBitmap(scaled, null, dst, paint)
            }
        }

        // Write mosaic.webp atomically.
        val outFile = mosaicFile(context, mode)
        val tmp = File(outFile.parentFile, outFile.name + ".tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                val ok = if (Build.VERSION.SDK_INT >= 30) {
                    outBmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 72, fos)
                } else {
                    @Suppress("DEPRECATION")
                    outBmp.compress(Bitmap.CompressFormat.WEBP, 72, fos)
                }
                if (!ok) throw IllegalStateException("compress failed")
            }
            try { outFile.delete() } catch (_: Throwable) {}
            if (!tmp.renameTo(outFile)) {
                tmp.copyTo(outFile, overwrite = true)
                tmp.delete()
            }
            writeSig(context, mode, sig)
        } catch (_: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
        }
    }

    private fun buildNonTouchingPicks(files: List<File>, rnd: Random): List<File?> {
        val target = COLS * ROWS
        if (files.isEmpty()) return List(target) { null }

        val unique = files.distinctBy { it.name }.toMutableList()
        unique.shuffle(rnd)

        val grid = arrayOfNulls<File>(target)
        val useCounts = linkedMapOf<File, Int>()
        unique.forEach { useCounts[it] = 0 }

        fun index(col: Int, row: Int): Int = row * COLS + col

        fun conflictsAt(candidate: File, col: Int, row: Int): Int {
            var conflicts = 0
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = col + dx
                    val ny = row + dy
                    if (nx !in 0 until COLS || ny !in 0 until ROWS) continue
                    if (grid[index(nx, ny)]?.name == candidate.name) conflicts++
                }
            }
            return conflicts
        }

        for (row in 0 until ROWS) {
            for (col in 0 until COLS) {
                // Exact rule: never place the same cover in any touching slot,
                // including corners. If there are not enough distinct covers yet,
                // leave the cell blank instead of placing a touching duplicate.
                val best = unique
                    .shuffled(rnd)
                    .filter { conflictsAt(it, col, row) == 0 }
                    .minWithOrNull(compareBy<File> { useCounts[it] ?: 0 }.thenBy { it.name })

                if (best != null) {
                    grid[index(col, row)] = best
                    useCounts[best] = (useCounts[best] ?: 0) + 1
                }
            }
        }

        // One pass to opportunistically fill blanks from least-used covers while
        // still honoring the no-touching-duplicates rule. This keeps early mosaics
        // as full as possible without ever accepting a duplicate neighbor.
        for (idx in 0 until target) {
            if (grid[idx] != null) continue
            val col = idx % COLS
            val row = idx / COLS
            val best = unique
                .shuffled(rnd)
                .filter { conflictsAt(it, col, row) == 0 }
                .minWithOrNull(compareBy<File> { useCounts[it] ?: 0 }.thenBy { it.name })
            if (best != null) {
                grid[idx] = best
                useCounts[best] = (useCounts[best] ?: 0) + 1
            }
        }

        return grid.toList()
    }

    private fun isUsableImage(file: File): Boolean {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun decodeSmallBitmap(file: File, targetPx: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            val (w, h) = opts.outWidth to opts.outHeight
            if (w <= 0 || h <= 0) return null
            val sample = computeInSampleSize(w, h, targetPx, targetPx)
            val opts2 = BitmapFactory.Options().apply {
                inJustDecodeBounds = false
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts2)
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeInSampleSize(w: Int, h: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (h > reqH || w > reqW) {
            var halfH = h / 2
            var halfW = w / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun centerCropSquare(src: Bitmap): Bitmap {
        val size = min(src.width, src.height)
        val x = (src.width - size) / 2
        val y = (src.height - size) / 2
        return Bitmap.createBitmap(src, x, y, size, size)
    }
}

@Composable
fun DynamicMosaicBackground(
    enabled: Boolean,
    mode: AppMode,
    modifier: Modifier = Modifier,
    scrimColor: Color = MaterialTheme.colorScheme.background
) {
    if (!enabled) return

    val context = LocalContext.current
    val version by MosaicArtCache.version(mode).collectAsStateWithLifecycle()

    // Load the prebuilt mosaic bitmap (generated from cached covers) off the main thread.
    val image: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, enabled, mode, version) {
        value = null
        if (!enabled) return@produceState
        value = withContext(Dispatchers.IO) {
            MosaicArtCache.ensureMosaic(context, mode)
            val dirName = when (mode) {
                AppMode.AUDIOBOOKS -> "mosaic_covers_audio"
                AppMode.BOOKS -> "mosaic_covers_books"
            }
            val f = File(File(File(context.filesDir, "mosaic_art"), dirName), "mosaic.webp")
            if (!f.exists()) return@withContext null
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return@withContext null
            bmp.asImageBitmap()
        }
    }

    Box(modifier.then(Modifier.fillMaxSize())) {
        if (image != null) {
            // Goal: show ~15 covers on screen at once.
            // Implementation: build a moderate-size mosaic (10x8 = 80 slots), then scale it at render time.
            // This keeps memory/disk cost stable while giving you a predictable on-screen tile count.
            val density = LocalDensity.current
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val viewportW = with(density) { maxWidth.toPx() }
                val viewportH = with(density) { maxHeight.toPx() }

                val baseTilePx = MosaicArtCache.TILE_BASE_PX.toFloat()
                val targetVisible = 15f

                val imgW = image!!.width.toFloat().coerceAtLeast(1f)
                val imgH = image!!.height.toFloat().coerceAtLeast(1f)

                // Scale that yields roughly targetVisible tiles on screen.
                // visible ≈ (viewportArea) / ( (baseTilePx * scale)^2 )
                val scaleFromVisible =
                    kotlin.math.sqrt((viewportW * viewportH) / (targetVisible * baseTilePx * baseTilePx))
                        .coerceAtLeast(1f)

                // Ensure the scaled mosaic fully covers the viewport in both dimensions,
                // so panning never reveals empty background.
                val scaleToCoverW = (viewportW / imgW).coerceAtLeast(1f)
                val scaleToCoverH = (viewportH / imgH).coerceAtLeast(1f)

                val scale = maxOf(scaleFromVisible, scaleToCoverW, scaleToCoverH)

                val dstW = imgW * scale
                val dstH = imgH * scale
                // Small overscan avoids 1px gaps from float->int rounding.
                val dstWOverscan = dstW + 2f
                val dstHOverscan = dstH + 2f
                val maxX = (dstWOverscan - viewportW).coerceAtLeast(0f)
                val maxY = (dstHOverscan - viewportH).coerceAtLeast(0f)

                val t = rememberInfiniteTransition(label = "mosaic_pan")
                val ox by t.animateFloat(
                    initialValue = 0f,
                    targetValue = maxX,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 52000, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "ox"
                )
                val oy by t.animateFloat(
                    initialValue = 0f,
                    targetValue = maxY,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 67000, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "oy"
                )

                val clampedOx = ox.coerceIn(0f, maxX)
                val clampedOy = oy.coerceIn(0f, maxY)

                ComposeCanvas(
                    modifier = Modifier
                        .fillMaxSize()
                        // Keep blur subtle: we want recognizable covers, not mush.
                        .blur(6.dp)
                ) {
                    // Draw the single large mosaic and pan within its bounds.
                    // Because dstW/dstH always cover the viewport, we never pan into "black space".
                    val img = image!!
                    drawImage(
                        image = img,
                        srcOffset = IntOffset(0, 0),
                        srcSize = IntSize(img.width, img.height),
                        dstOffset = IntOffset(
                            -clampedOx.roundToInt(),
                            -clampedOy.roundToInt()
                        ),
                        dstSize = IntSize(
                            dstWOverscan.roundToInt().coerceAtLeast(1),
                            dstHOverscan.roundToInt().coerceAtLeast(1)
                        ),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
                    )
                }
            }
        }

        // Scrim for readability.
        // If there is no mosaic yet, make this fully opaque so the app looks normal.
        val scrimAlpha = if (image != null) 0.40f else 1.0f
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = scrimAlpha))
        )
    }
}
