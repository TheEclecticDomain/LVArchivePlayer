package theeclecticdomain.lvarchiveplayer.local

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

object AudioSnippetExtractor {
    private const val TARGET_SAMPLE_RATE = 16_000

    fun extractPcm16Mono16k(
        context: Context,
        uri: Uri,
        startMs: Long,
        durationMs: Long,
    ): ByteArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, emptyMap())
        val trackIndex = (0 until extractor.trackCount).firstOrNull { idx ->
            extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IllegalStateException("No audio track")

        extractor.selectTrack(trackIndex)
        val format = extractor.getTrackFormat(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IllegalStateException("Missing mime")
        val srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val startUs = startMs.coerceAtLeast(0L) * 1000L
        val endUs = (startMs + durationMs).coerceAtLeast(startMs) * 1000L
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val bufferInfo = MediaCodec.BufferInfo()
        val rawBytes = ByteArrayOutputStream()
        var inputDone = false
        var outputDone = false

        while (!outputDone) {
            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val inputBuffer = codec.getInputBuffer(inputIndex) ?: ByteBuffer.allocate(0)
                    val sampleSize = extractor.readSampleData(inputBuffer, 0)
                    val sampleTime = extractor.sampleTime
                    if (sampleSize < 0 || sampleTime < 0 || sampleTime > endUs) {
                        codec.queueInputBuffer(
                            inputIndex,
                            0,
                            0,
                            0L,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, sampleSize, sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                outputIndex >= 0 -> {
                    val outputBuffer = codec.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs >= startUs) {
                        val copy = ByteArray(bufferInfo.size)
                        outputBuffer.position(bufferInfo.offset)
                        outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        outputBuffer.get(copy)
                        rawBytes.write(copy)
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
            }
        }

        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { extractor.release() }

        val pcm16 = rawBytes.toByteArray()
        if (pcm16.isEmpty()) return pcm16
        val mono = downmixToMono(pcm16, srcChannels)
        return if (srcSampleRate == TARGET_SAMPLE_RATE) mono else resample16leMono(mono, srcSampleRate, TARGET_SAMPLE_RATE)
    }

    fun extractBestVoicedPcm16Mono16k(
        context: Context,
        uri: Uri,
        startMs: Long,
        scanDurationMs: Long,
        targetWindowMs: Long,
    ): ByteArray {
        val raw = extractPcm16Mono16k(context, uri, startMs, scanDurationMs)
        if (raw.isEmpty()) return raw
        return selectBestVoicedSlice(raw, TARGET_SAMPLE_RATE, targetWindowMs)
    }

    private fun selectBestVoicedSlice(bytes: ByteArray, sampleRate: Int, targetWindowMs: Long): ByteArray {
        if (bytes.isEmpty()) return bytes
        val totalSamples = bytes.size / 2
        val targetSamples = ((targetWindowMs.coerceAtLeast(1000L) * sampleRate) / 1000L).toInt().coerceAtLeast(sampleRate)
        if (totalSamples <= targetSamples) return bytes

        val chunkSamples = max(sampleRate / 2, 1)
        val chunkBytes = chunkSamples * 2
        val chunkCount = bytes.size / chunkBytes
        if (chunkCount <= 1) return bytes

        val chunksNeeded = max(1, targetSamples / chunkSamples)
        var bestStartChunk = 0
        var bestScore = Double.NEGATIVE_INFINITY

        for (startChunk in 0..(chunkCount - chunksNeeded)) {
            var sumRms = 0.0
            var voicedChunks = 0
            for (offset in 0 until chunksNeeded) {
                val from = (startChunk + offset) * chunkBytes
                val to = minOf(bytes.size, from + chunkBytes)
                val rms = rms16le(bytes, from, to)
                sumRms += rms
                if (rms >= 1200.0) voicedChunks += 1
            }
            val avgRms = sumRms / chunksNeeded.toDouble()
            val score = avgRms + (voicedChunks * 200.0)
            if (score > bestScore) {
                bestScore = score
                bestStartChunk = startChunk
            }
        }

        val from = bestStartChunk * chunkBytes
        val desiredBytes = targetSamples * 2
        val to = minOf(bytes.size, from + desiredBytes)
        return bytes.copyOfRange(from, to)
    }

    private fun rms16le(bytes: ByteArray, start: Int, end: Int): Double {
        if (end <= start + 1) return 0.0
        val shortBuffer = ByteBuffer.wrap(bytes, start, end - start).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var sumSquares = 0.0
        var count = 0
        while (shortBuffer.hasRemaining()) {
            val value = shortBuffer.get().toDouble()
            sumSquares += value * value
            count += 1
        }
        if (count == 0) return 0.0
        return sqrt(sumSquares / count.toDouble())
    }

    private fun downmixToMono(bytes: ByteArray, channels: Int): ByteArray {
        if (channels <= 1) return bytes
        val src = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val totalFrames = src.limit() / channels
        val out = ByteArray(totalFrames * 2)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until totalFrames) {
            var sum = 0
            for (ch in 0 until channels) {
                sum += src.get(frame * channels + ch).toInt()
            }
            val avg = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            outBuf.putShort(avg)
        }
        return out
    }

    private fun resample16leMono(bytes: ByteArray, srcRate: Int, dstRate: Int): ByteArray {
        if (srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) return bytes
        val src = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val srcLen = src.limit()
        if (srcLen <= 1) return bytes
        val dstLen = ((srcLen.toDouble() * dstRate.toDouble()) / srcRate.toDouble()).roundToInt().coerceAtLeast(1)
        val out = ByteArray(dstLen * 2)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        for (i in 0 until dstLen) {
            val srcPos = i * ratio
            val idx = srcPos.toInt().coerceIn(0, srcLen - 1)
            val frac = srcPos - idx
            val a = src.get(idx).toInt()
            val b = src.get((idx + 1).coerceAtMost(srcLen - 1)).toInt()
            val value = (a + ((b - a) * frac)).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outBuf.putShort(value.toShort())
        }
        return out
    }
}
