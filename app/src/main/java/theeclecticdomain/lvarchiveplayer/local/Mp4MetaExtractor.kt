package theeclecticdomain.lvarchiveplayer.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Extract metadata from arbitrary user-provided MP4/M4A/M4B files.
 *
 * Goals:
 * - Chapters: best-effort support for common MP4 chapter formats.
 *   - Nero chapter markers in the `chpl` atom (common when created by ffmpeg)
 *   - QuickTime chapter track (common in many M4B audiobooks)
 * - Cover art:
 *   - Prefer Android MediaMetadataRetriever embedded picture.
 *   - Fallback: parse `covr` atom under moov/udta/meta/ilst.
 */
object Mp4MetaExtractor {

    data class Chapter(val title: String, val startMs: Long)

    data class Result(
        val durationMs: Long,
        val chapters: List<Chapter>,
        val coverBytes: ByteArray?
    )

    fun extract(context: Context, uri: Uri): Result {
        val (durationMs, embeddedCover) = extractBasicWithMMR(context, uri)
        val chapters = try {
            val chpl = extractChaptersChpl(context, uri, durationMs)
            if (chpl.isNotEmpty()) chpl else extractChaptersQuickTime(context, uri, durationMs)
        } catch (_: Throwable) { emptyList() }
        val cover = embeddedCover ?: try { extractCoverCovr(context, uri) } catch (_: Throwable) { null }
        return Result(
            durationMs = durationMs,
            chapters = chapters,
            coverBytes = cover
        )
    }

    /**
     * QuickTime chapter track.
     *
     * We locate the chapter track via the audio track's track-reference ('tref' -> 'chap'),
     * then parse timed-text samples and their timestamps.
     */
    private fun extractChaptersQuickTime(context: Context, uri: Uri, durationMsHint: Long): List<Chapter> {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val moov = findTopLevelBox(ch, "moov") ?: return emptyList()
                val traks = findChildren(ch, moov.first, moov.second, "trak")
                if (traks.isEmpty()) return emptyList()

                data class TrakInfo(
                    val trakStart: Long,
                    val trakSize: Long,
                    val trackId: Int,
                    val handler: String,
                    val chapRefs: List<Int>
                )

                val infos = ArrayList<TrakInfo>()
                for (t in traks) {
                    val tkhd = findBoxRecursive(ch, t.first, t.second, "tkhd") ?: continue
                    val trackId = parseTkhdTrackId(readBoxPayload(ch, tkhd.first, tkhd.second))
                    if (trackId <= 0) continue
                    val hdlr = findBoxRecursive(ch, t.first, t.second, "hdlr")
                    val handler = if (hdlr != null) parseHdlrHandlerType(readBoxPayload(ch, hdlr.first, hdlr.second)) else ""
                    val chap = findChapRefTrackIds(ch, t.first, t.second)
                    infos.add(TrakInfo(t.first, t.second, trackId, handler, chap))
                }

                val chapterTrackIds = infos.filter { it.handler == "soun" }.flatMap { it.chapRefs }.distinct()
                if (chapterTrackIds.isEmpty()) return emptyList()
                val chapTrak = infos.firstOrNull { chapterTrackIds.contains(it.trackId) } ?: return emptyList()

                val mdhd = findBoxRecursive(ch, chapTrak.trakStart, chapTrak.trakSize, "mdhd") ?: return emptyList()
                val mdhdPayload = readBoxPayload(ch, mdhd.first, mdhd.second)
                val timescale = parseMdhdTimescale(mdhdPayload).coerceAtLeast(1)

                val stbl = findBoxRecursive(ch, chapTrak.trakStart, chapTrak.trakSize, "stbl") ?: return emptyList()
                val stts = findBoxRecursive(ch, stbl.first, stbl.second, "stts") ?: return emptyList()
                val stsz = findBoxRecursive(ch, stbl.first, stbl.second, "stsz") ?: return emptyList()
                val stsc = findBoxRecursive(ch, stbl.first, stbl.second, "stsc") ?: return emptyList()
                val stco = findBoxRecursive(ch, stbl.first, stbl.second, "stco")
                val co64 = findBoxRecursive(ch, stbl.first, stbl.second, "co64")
                val chunkOffsets = when {
                    stco != null -> parseStco(readBoxPayload(ch, stco.first, stco.second)).map { it.toLong() }
                    co64 != null -> parseCo64(readBoxPayload(ch, co64.first, co64.second))
                    else -> emptyList()
                }
                if (chunkOffsets.isEmpty()) return emptyList()

                val sampleDeltas = parseStts(readBoxPayload(ch, stts.first, stts.second))
                val sampleSizes = parseStsz(readBoxPayload(ch, stsz.first, stsz.second))
                if (sampleSizes.isEmpty()) return emptyList()

                val stscEntries = parseStsc(readBoxPayload(ch, stsc.first, stsc.second))
                if (stscEntries.isEmpty()) return emptyList()

                val sampleOffsets = buildSampleOffsets(chunkOffsets, sampleSizes, stscEntries)
                var startTimesMs = buildSampleStartTimesMs(sampleSizes.size, sampleDeltas, timescale)

                // Some files have inconsistent/buggy timescale metadata. If computed start times
                // are wildly beyond the known duration, rescale them to fit.
                if (durationMsHint > 0L && startTimesMs.isNotEmpty()) {
                    val maxStart = startTimesMs.maxOrNull() ?: 0L
                    if (maxStart > durationMsHint * 2) {
                        val factor = durationMsHint.toDouble() / maxStart.toDouble()
                        startTimesMs = startTimesMs.map { (it.toDouble() * factor).toLong() }
                    }
                }

                val chapters = ArrayList<Chapter>(sampleSizes.size)
                for (i in 0 until sampleSizes.size) {
                    val off = sampleOffsets.getOrNull(i) ?: continue
                    val sz = sampleSizes[i]
                    if (sz <= 0) continue
                    val bytes = ByteArray(sz)
                    val bb = ByteBuffer.wrap(bytes)
                    ch.position(off)
                    while (bb.hasRemaining()) {
                        if (ch.read(bb) < 0) break
                    }
                    val title = decodeQuickTimeTextSample(bytes).ifBlank { "Chapter ${i + 1}" }
                    val startMs = (startTimesMs.getOrNull(i) ?: 0L).coerceAtLeast(0L)
                    chapters.add(Chapter(title, startMs))
                }

                return chapters.distinctBy { it.startMs }.sortedBy { it.startMs }
            }
        }
        return emptyList()
    }

    private fun extractBasicWithMMR(context: Context, uri: Uri): Pair<Long, ByteArray?> {
        val mmr = MediaMetadataRetriever()
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                mmr.setDataSource(pfd.fileDescriptor)
            } ?: run {
                // Fallback for file://
                mmr.setDataSource(context, uri)
            }
            val d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val pic = mmr.embeddedPicture
            d to pic
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }

    /**
     * Parse the Nero-style chapter marker atom `chpl`.
     *
     * Timestamp units in the wild vary. A common value is 1/10,000,000s.
     * We try to infer a reasonable scale using the known duration.
     */
    private fun extractChaptersChpl(context: Context, uri: Uri, durationMsHint: Long): List<Chapter> {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val moov = findTopLevelBox(ch, "moov") ?: return emptyList()
                val chpl = findBoxRecursive(ch, moov.first, moov.second, "chpl") ?: return emptyList()
                val data = readBoxPayload(ch, chpl.first, chpl.second)
                return parseChpl(data, durationMsHint)
            }
        }
        return emptyList()
    }

    private fun parseChpl(payload: ByteArray, durationMsHint: Long): List<Chapter> {
        if (payload.isEmpty()) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        if (buf.remaining() < 8) return emptyList()

        // chpl: version(1) flags(3) then chapterCount(1) ...
        buf.get() // version
        buf.get(); buf.get(); buf.get() // flags
        if (!buf.hasRemaining()) return emptyList()
        val count = (buf.get().toInt() and 0xFF)
        if (count <= 0) return emptyList()

        data class Raw(val t: Long, val title: String)
        val raw = ArrayList<Raw>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 8 + 1) break
            val ts = buf.long
            val titleLen = (buf.get().toInt() and 0xFF)
            if (buf.remaining() < titleLen) break
            val b = ByteArray(titleLen)
            buf.get(b)
            val title = try { String(b, Charsets.UTF_8) } catch (_: Throwable) { "" }
            raw.add(Raw(ts, title))
        }
        if (raw.isEmpty()) return emptyList()

        // Infer timestamp unit.
        val last = raw.maxOf { it.t }
        val durMs = durationMsHint.coerceAtLeast(1L)
        // Candidate scales: 1e-7s (divide by 10000 -> ms) and 1ms (divide by 1).
        fun score(scaleDivToMs: Double): Double {
            val lastMs = last / scaleDivToMs
            val ratio = lastMs / durMs.toDouble()
            return kotlin.math.abs(1.0 - ratio)
        }
        val div1 = 1.0
        val div10000 = 10000.0
        val chosenDiv = if (score(div10000) < score(div1)) div10000 else div1

        return raw
            .sortedBy { it.t }
            .mapIndexed { idx, r ->
                val startMs = (r.t / chosenDiv).toLong().coerceAtLeast(0L)
                val title = r.title.trim().ifBlank { "Chapter ${idx + 1}" }
                Chapter(title = title, startMs = startMs)
            }
            .distinctBy { it.startMs }
    }

    /** Attempt to parse cover art from `covr` atom (iTunes-style cover). */
    private fun extractCoverCovr(context: Context, uri: Uri): ByteArray? {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val moov = findTopLevelBox(ch, "moov") ?: return null
                // Locate .../udta/meta/ilst/covr/data
                val udta = findBoxRecursive(ch, moov.first, moov.second, "udta") ?: return null
                val meta = findBoxRecursive(ch, udta.first, udta.second, "meta") ?: return null
                val ilst = findBoxRecursive(ch, meta.first, meta.second, "ilst") ?: return null
                val covr = findBoxRecursive(ch, ilst.first, ilst.second, "covr") ?: return null
                val data = findBoxRecursive(ch, covr.first, covr.second, "data") ?: return null
                val payload = readBoxPayload(ch, data.first, data.second)
                if (payload.size <= 16) return null
                // data box payload: 8 bytes (type/locale) then actual bytes
                return payload.copyOfRange(16, payload.size)
            }
        }
        return null
    }

    // ---- QuickTime chapter-track parsing helpers ----

    private fun parseTkhdTrackId(payload: ByteArray): Int {
        if (payload.size < 20) return -1
        val version = payload[0].toInt() and 0xFF
        val trackIdOffset = if (version == 1) 20 else 12
        if (payload.size < trackIdOffset + 4) return -1
        return ByteBuffer.wrap(payload, trackIdOffset, 4).order(ByteOrder.BIG_ENDIAN).int
    }

    private fun parseHdlrHandlerType(payload: ByteArray): String {
        // hdlr: version/flags (4), pre_defined(4), handler_type(4)
        if (payload.size < 12) return ""
        return String(payload.copyOfRange(8, 12), Charsets.ISO_8859_1)
    }

    private fun parseMdhdTimescale(payload: ByteArray): Int {
        if (payload.size < 20) return 1
        val version = payload[0].toInt() and 0xFF
        // mdhd layout:
        // v0: version/flags(4) + creation(4) + modification(4) + timescale(4)
        // v1: version/flags(4) + creation(8) + modification(8) + timescale(4)
        val off = if (version == 1) 20 else 12
        if (payload.size < off + 4) return 1
        return ByteBuffer.wrap(payload, off, 4).order(ByteOrder.BIG_ENDIAN).int
    }

    private fun findChapRefTrackIds(ch: FileChannel, trakStart: Long, trakSize: Long): List<Int> {
        val tref = findBoxRecursive(ch, trakStart, trakSize, "tref") ?: return emptyList()
        val chap = findBoxRecursive(ch, tref.first, tref.second, "chap") ?: return emptyList()
        val payload = readBoxPayload(ch, chap.first, chap.second)
        if (payload.isEmpty()) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val out = ArrayList<Int>()
        while (buf.remaining() >= 4) out.add(buf.int)
        return out.filter { it > 0 }
    }

    private data class StscEntry(val firstChunk: Int, val samplesPerChunk: Int)

    private fun parseStsc(payload: ByteArray): List<StscEntry> {
        if (payload.size < 16) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val entryCount = buf.int
        val out = ArrayList<StscEntry>(entryCount)
        for (i in 0 until entryCount) {
            if (buf.remaining() < 12) break
            val firstChunk = buf.int
            val samplesPerChunk = buf.int
            buf.int // sample_description_index
            out.add(StscEntry(firstChunk, samplesPerChunk))
        }
        return out
    }

    private fun parseStco(payload: ByteArray): List<Int> {
        if (payload.size < 12) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val count = buf.int
        val out = ArrayList<Int>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 4) break
            out.add(buf.int)
        }
        return out
    }

    private fun parseCo64(payload: ByteArray): List<Long> {
        if (payload.size < 12) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val count = buf.int
        val out = ArrayList<Long>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 8) break
            out.add(buf.long)
        }
        return out
    }

    private fun parseStsz(payload: ByteArray): List<Int> {
        if (payload.size < 20) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val sampleSize = buf.int
        val sampleCount = buf.int
        if (sampleCount <= 0) return emptyList()
        if (sampleSize != 0) return List(sampleCount) { sampleSize }
        val out = ArrayList<Int>(sampleCount)
        for (i in 0 until sampleCount) {
            if (buf.remaining() < 4) break
            out.add(buf.int)
        }
        return out
    }

    private fun parseStts(payload: ByteArray): List<Pair<Int, Int>> {
        if (payload.size < 16) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val entryCount = buf.int
        val out = ArrayList<Pair<Int, Int>>(entryCount)
        for (i in 0 until entryCount) {
            if (buf.remaining() < 8) break
            val count = buf.int
            val delta = buf.int
            out.add(count to delta)
        }
        return out
    }

    private fun buildSampleStartTimesMs(sampleCount: Int, stts: List<Pair<Int, Int>>, timescale: Int): List<Long> {
        val out = ArrayList<Long>(sampleCount)
        var acc = 0L
        var written = 0
        for ((count, delta) in stts) {
            for (i in 0 until count) {
                if (written >= sampleCount) break
                out.add(acc * 1000L / timescale)
                acc += delta.toLong()
                written++
            }
            if (written >= sampleCount) break
        }
        while (out.size < sampleCount) out.add(acc * 1000L / timescale)
        return out
    }

    private fun buildSampleOffsets(chunkOffsets: List<Long>, sampleSizes: List<Int>, stsc: List<StscEntry>): List<Long> {
        val out = ArrayList<Long>(sampleSizes.size)
        val entries = stsc.sortedBy { it.firstChunk }
        var sampleIndex = 0
        for (chunkIndex1 in 1..chunkOffsets.size) {
            val spc = samplesPerChunkFor(entries, chunkIndex1)
            var off = chunkOffsets[chunkIndex1 - 1]
            for (i in 0 until spc) {
                if (sampleIndex >= sampleSizes.size) break
                out.add(off)
                off += sampleSizes[sampleIndex].toLong().coerceAtLeast(0L)
                sampleIndex++
            }
            if (sampleIndex >= sampleSizes.size) break
        }
        return out
    }

    private fun samplesPerChunkFor(entries: List<StscEntry>, chunkIndex1: Int): Int {
        var current = entries.first().samplesPerChunk
        for (i in entries.indices) {
            val e = entries[i]
            val nextFirst = entries.getOrNull(i + 1)?.firstChunk ?: Int.MAX_VALUE
            if (chunkIndex1 >= e.firstChunk && chunkIndex1 < nextFirst) {
                current = e.samplesPerChunk
                break
            }
        }
        return current.coerceAtLeast(1)
    }

    private fun decodeQuickTimeTextSample(sample: ByteArray): String {
        if (sample.size < 2) return ""
        val len = ((sample[0].toInt() and 0xFF) shl 8) or (sample[1].toInt() and 0xFF)
        val start = 2
        val end = (start + len).coerceAtMost(sample.size)
        if (end <= start) return ""
        val bytes = sample.copyOfRange(start, end)
        return try {
            String(bytes, Charsets.UTF_8).trim()
        } catch (_: Throwable) {
            try {
                String(bytes, Charsets.UTF_16BE).trim()
            } catch (_: Throwable) {
                String(bytes, Charsets.ISO_8859_1).trim()
            }
        }
    }

    // ---- MP4 box helpers (best-effort, non-frag) ----

    private fun readU32(ch: FileChannel, pos: Long): Long {
        val b = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
        ch.position(pos)
        ch.read(b)
        b.flip()
        return (b.int.toLong() and 0xFFFFFFFFL)
    }

    private fun readType(ch: FileChannel, pos: Long): String {
        val b = ByteBuffer.allocate(4)
        ch.position(pos)
        ch.read(b)
        b.flip()
        val arr = ByteArray(4)
        b.get(arr)
        return String(arr, Charsets.ISO_8859_1)
    }

    private fun boxHeaderSize(size32: Long): Long = if (size32 == 1L) 16L else 8L

    private fun readU64(ch: FileChannel, pos: Long): Long {
        val b = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
        ch.position(pos)
        ch.read(b)
        b.flip()
        return b.long
    }

    private fun findTopLevelBox(ch: FileChannel, type: String): Pair<Long, Long>? {
        var p = 0L
        val len = ch.size()
        while (p + 8 <= len) {
            val sz32 = readU32(ch, p)
            val t = readType(ch, p + 4)
            val header = boxHeaderSize(sz32)
            val sz = if (sz32 == 1L) readU64(ch, p + 8) else sz32
            if (sz <= 0) break
            if (t == type) return (p to sz)
            p += sz
        }
        return null
    }

    private val containerTypes = setOf(
        "moov","trak","mdia","minf","stbl","edts","udta","meta","ilst","mvex","moof","traf","mfra"
    )

    private fun findBoxRecursive(ch: FileChannel, start: Long, size: Long, type: String): Pair<Long, Long>? {
        val end = start + size
        // Skip this box header.
        val sz32 = readU32(ch, start)
        val header = boxHeaderSize(sz32)
        // 'meta' includes 4 bytes version/flags after header.
        val parentType = readType(ch, start + 4)
        var p = start + header + if (parentType == "meta") 4L else 0L
        while (p + 8 <= end) {
            val sz32 = readU32(ch, p)
            val t = readType(ch, p + 4)
            val sz = if (sz32 == 1L) readU64(ch, p + 8) else sz32
            if (sz <= 0) break
            if (t == type) return (p to sz)
            val isContainer = containerTypes.contains(t)
            if (isContainer) {
                val child = findBoxRecursive(ch, p, sz, type)
                if (child != null) return child
            }
            p += sz
        }
        return null
    }

    private fun findChildren(ch: FileChannel, start: Long, size: Long, childType: String): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        val end = start + size
        val sz32 = readU32(ch, start)
        val header = boxHeaderSize(sz32)
        val parentType = readType(ch, start + 4)
        var p = start + header + if (parentType == "meta") 4L else 0L
        while (p + 8 <= end) {
            val csz32 = readU32(ch, p)
            val t = readType(ch, p + 4)
            val csz = if (csz32 == 1L) readU64(ch, p + 8) else csz32
            if (csz <= 0) break
            if (t == childType) out.add(p to csz)
            p += csz
        }
        return out
    }

    private fun readBoxPayload(ch: FileChannel, start: Long, size: Long): ByteArray {
        val sz32 = readU32(ch, start)
        val header = boxHeaderSize(sz32)
        val payloadStart = start + header
        val payloadSize = (size - header).coerceAtLeast(0L)
        val out = ByteArray(payloadSize.toInt())
        val buf = ByteBuffer.wrap(out)
        ch.position(payloadStart)
        while (buf.hasRemaining()) {
            if (ch.read(buf) < 0) break
        }
        return out
    }

    fun writeCoverToInternal(context: Context, bookId: String, coverBytes: ByteArray, ext: String = "jpg"): String {
        val dir = File(context.filesDir, "local_covers")
        if (!dir.exists()) dir.mkdirs()
        val safeExt = ext.lowercase().let { if (it == "png") "png" else "jpg" }
        val outFile = File(dir, "$bookId.$safeExt")
        FileOutputStream(outFile).use { it.write(coverBytes) }
        return Uri.fromFile(outFile).toString()
    }
}
