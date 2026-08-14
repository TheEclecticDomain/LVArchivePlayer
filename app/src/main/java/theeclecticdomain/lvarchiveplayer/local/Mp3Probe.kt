package theeclecticdomain.lvarchiveplayer.local

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight MP3 duration estimator.
 *
 * Strategy:
 *  - Fetch a small byte range from the start of the file.
 *  - Parse ID3v2 (if present) and locate the first MPEG frame header.
 *  - Read bitrate from the header (CBR assumption).
 *  - Estimate duration from total size (from Content-Range / Content-Length).
 *
 * This is intentionally simple and network-friendly (good for slow connections).
 */
object Mp3Probe {

    /** Returns estimated duration in milliseconds, or null if it can't be determined. */
    fun estimateDurationMs(url: String, timeoutMs: Int = 12_000): Long? {
        val (headBytes, totalSize) = fetchHeadRange(url, timeoutMs) ?: return null
        if (totalSize <= 0L) return null

        val header = findFirstMpegHeader(headBytes) ?: return null
        val bitrateKbps = header.bitrateKbps
        if (bitrateKbps <= 0) return null

        val bitrateBps = bitrateKbps.toLong() * 1000L
        // durationSeconds = (bytes * 8) / bitsPerSecond
        val durationMs = (totalSize * 8_000L) / bitrateBps
        return durationMs.takeIf { it > 0 }
    }

    private data class MpegHeader(val bitrateKbps: Int)

    private fun fetchHeadRange(url: String, timeoutMs: Int): Pair<ByteArray, Long>? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=0-65535")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", "LVArchivePlayer/1.0")
        }

        return try {
            conn.connect()
            val totalSize = parseTotalSize(conn)
            val bytes = conn.inputStream.use { it.readAtMost(64 * 1024) }
            if (bytes.isEmpty()) null else (bytes to totalSize)
        } catch (_: Exception) {
            null
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }

    private fun parseTotalSize(conn: HttpURLConnection): Long {
        // Prefer Content-Range: "bytes 0-65535/1234567"
        val contentRange = conn.getHeaderField("Content-Range")
        if (!contentRange.isNullOrBlank()) {
            val slash = contentRange.lastIndexOf('/')
            if (slash >= 0 && slash + 1 < contentRange.length) {
                val totalStr = contentRange.substring(slash + 1).trim()
                totalStr.toLongOrNull()?.let { return it }
            }
        }

        // Fallback: Content-Length (may be the range length on 206)
        val len = conn.getHeaderFieldLong("Content-Length", -1L)
        return if (len > 0) len else -1L
    }

    private fun InputStream.readAtMost(maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(maxBytes)
        val buf = ByteArray(8 * 1024)
        var remaining = maxBytes
        while (remaining > 0) {
            val read = read(buf, 0, minOf(buf.size, remaining))
            if (read <= 0) break
            out.write(buf, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    private fun findFirstMpegHeader(data: ByteArray): MpegHeader? {
        var offset = 0

        // Skip ID3v2
        if (data.size >= 10 && data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()) {
            val tagSize = syncSafeToInt(data, 6)
            val headerSize = 10
            offset = (headerSize + tagSize).coerceAtMost(data.size)
        }

        // Scan for frame sync
        for (i in offset until data.size - 4) {
            val b1 = data[i].toInt() and 0xFF
            val b2 = data[i + 1].toInt() and 0xFF
            if (b1 == 0xFF && (b2 and 0xE0) == 0xE0) {
                val hdr = parseHeader(data, i)
                if (hdr != null) return hdr
            }
        }
        return null
    }

    private fun syncSafeToInt(b: ByteArray, start: Int): Int {
        if (start + 3 >= b.size) return 0
        val b0 = b[start].toInt() and 0x7F
        val b1 = b[start + 1].toInt() and 0x7F
        val b2 = b[start + 2].toInt() and 0x7F
        val b3 = b[start + 3].toInt() and 0x7F
        return (b0 shl 21) or (b1 shl 14) or (b2 shl 7) or b3
    }

    private fun parseHeader(data: ByteArray, i: Int): MpegHeader? {
        if (i + 3 >= data.size) return null
        val b2 = data[i + 1].toInt() and 0xFF
        val b3 = data[i + 2].toInt() and 0xFF
        val b4 = data[i + 3].toInt() and 0xFF

        val versionId = (b2 shr 3) and 0x03
        val layer = (b2 shr 1) and 0x03
        val bitrateIndex = (b3 shr 4) and 0x0F
        val sampleRateIndex = (b3 shr 2) and 0x03

        // Reject invalid
        if (versionId == 0x01) return null // reserved
        if (layer != 0x01) return null // We only handle Layer III (01)
        if (bitrateIndex == 0x00 || bitrateIndex == 0x0F) return null
        if (sampleRateIndex == 0x03) return null

        val isMpeg1 = versionId == 0x03
        val bitrateKbps = if (isMpeg1) {
            MPEG1_L3_BITRATES[bitrateIndex] ?: 0
        } else {
            // MPEG2 / 2.5 Layer III
            MPEG2_L3_BITRATES[bitrateIndex] ?: 0
        }

        if (bitrateKbps <= 0) return null
        return MpegHeader(bitrateKbps)
    }

    private val MPEG1_L3_BITRATES = mapOf(
        1 to 32, 2 to 40, 3 to 48, 4 to 56, 5 to 64, 6 to 80, 7 to 96, 8 to 112,
        9 to 128, 10 to 160, 11 to 192, 12 to 224, 13 to 256, 14 to 320
    )

    private val MPEG2_L3_BITRATES = mapOf(
        1 to 8, 2 to 16, 3 to 24, 4 to 32, 5 to 40, 6 to 48, 7 to 56, 8 to 64,
        9 to 80, 10 to 96, 11 to 112, 12 to 128, 13 to 144, 14 to 160
    )
}
