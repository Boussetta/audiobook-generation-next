package com.example.test2

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

object AudioDecodeUtils {
    private const val TAG = "AudioDecodeUtils"
    private const val TARGET_SAMPLE_RATE = 16000
    private const val TARGET_CHANNELS = 1
    private const val CHUNK_SIZE = 8192 // bytes per chunk (4096 samples @ 16-bit)

    /**
     * Decodes audio from Uri to PCM 16-bit mono 16kHz format.
     * @param startTimeMs seek start (approx). Used after user seeks (e.g. 30:00).
     */
    fun decodeAudioToSequence(
        context: Context,
        audioUri: Uri,
        startTimeMs: Long = 0L
    ): Sequence<ByteArray> = sequence {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, audioUri, null)

            val trackIndex = findAudioTrack(extractor)
            if (trackIndex < 0) {
                Log.e(TAG, "No audio track found in file")
                return@sequence
            }

            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
            val inputSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val inputChannelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            // ✅ Seek for faster “transcribe from 30:00”
            if (startTimeMs > 0L) {
                val seekUs = startTimeMs * 1000L
                try {
                    extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

                    // ✅ Safety: some formats may land invalid; fallback to 0
                    if (extractor.sampleTime < 0) {
                        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    }

                    Log.d(TAG, "Extractor seekTo $startTimeMs ms")
                } catch (e: Exception) {
                    Log.w(TAG, "Extractor seek failed, continuing from start", e)
                }
            }

            Log.d(TAG, "Audio format: mime=$mime, sampleRate=$inputSampleRate, channels=$inputChannelCount")

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            val resampler = if (inputSampleRate != TARGET_SAMPLE_RATE) {
                StreamingLinearResampler(inputSampleRate, TARGET_SAMPLE_RATE)
            } else null

            val chunkSamples = CHUNK_SIZE / 2
            val pending = ShortArray(chunkSamples)
            var pendingCount = 0

            suspend fun SequenceScope<ByteArray>.flushPendingIfAny() {
                if (pendingCount > 0) {
                    yield(convertShortArrayToByteArray(pending.copyOf(pendingCount)))
                    pendingCount = 0
                }
            }

            suspend fun SequenceScope<ByteArray>.emitSamples(samples: ShortArray) {
                var idx = 0
                while (idx < samples.size) {
                    val toCopy = minOf(chunkSamples - pendingCount, samples.size - idx)
                    System.arraycopy(samples, idx, pending, pendingCount, toCopy)
                    pendingCount += toCopy
                    idx += toCopy

                    if (pendingCount == chunkSamples) {
                        yield(convertShortArrayToByteArray(pending))
                        pendingCount = 0
                    }
                }
            }

            while (!outputDone) {
                if (!inputDone) {
                    val inputBufferId = codec.dequeueInputBuffer(10000)
                    if (inputBufferId >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputBufferId)
                        inputBuffer?.clear()

                        val sampleSize = extractor.readSampleData(inputBuffer!!, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inputBufferId,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val presentationTimeUs = extractor.sampleTime
                            codec.queueInputBuffer(inputBufferId, 0, sampleSize, presentationTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }

                val outputBufferId = codec.dequeueOutputBuffer(bufferInfo, 10000)
                when {
                    outputBufferId >= 0 -> {
                        val outputBuffer = codec.getOutputBuffer(outputBufferId)

                        if (bufferInfo.size > 0 && outputBuffer != null) {
                            outputBuffer.position(bufferInfo.offset)
                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)

                            val decoded = convertToShortArray(outputBuffer)

                            val mono = if (inputChannelCount != TARGET_CHANNELS) {
                                convertToMono(decoded, inputChannelCount)
                            } else decoded

                            val processed = if (resampler != null) {
                                resampler.process(mono)
                            } else mono

                            emitSamples(processed)
                        }

                        codec.releaseOutputBuffer(outputBufferId, false)

                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                            flushPendingIfAny()
                        }
                    }

                    outputBufferId == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        Log.d(TAG, "Output format changed: ${codec.outputFormat}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error decoding audio", e)
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) return i
        }
        return -1
    }

    private fun convertToShortArray(buffer: ByteBuffer): ShortArray {
        val byteArray = ByteArray(buffer.remaining())
        buffer.get(byteArray)

        val shortBuffer = ByteBuffer.wrap(byteArray)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()

        val out = ShortArray(shortBuffer.remaining())
        shortBuffer.get(out)
        return out
    }

    private fun convertShortArrayToByteArray(samples: ShortArray): ByteArray {
        val bb = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) bb.putShort(s)
        return bb.array()
    }

    private fun convertToMono(samples: ShortArray, channels: Int): ShortArray {
        if (channels <= 1) return samples
        val mono = ShortArray(samples.size / channels)
        for (i in mono.indices) {
            var sum = 0
            for (ch in 0 until channels) sum += samples[i * channels + ch].toInt()
            mono[i] = (sum / channels).toShort()
        }
        return mono
    }

    /**
     * Streaming linear resampler (keeps fractional position across chunks) → no drift.
     */
    private class StreamingLinearResampler(inputRate: Int, outputRate: Int) {
        private val ratio = inputRate.toDouble() / outputRate.toDouble()
        private var srcPos = 0.0
        private var carry: Short? = null

        fun process(input: ShortArray): ShortArray {
            if (input.isEmpty()) return ShortArray(0)

            val work: ShortArray = if (carry != null) {
                ShortArray(input.size + 1).also { arr ->
                    arr[0] = carry!!
                    System.arraycopy(input, 0, arr, 1, input.size)
                }
            } else input

            if (work.size < 2) {
                carry = work.last()
                return ShortArray(0)
            }

            val estimated = ((work.size - 1 - srcPos) / ratio).toInt().coerceAtLeast(0) + 1
            val out = ShortArray(estimated)
            var outCount = 0

            while (srcPos < work.size - 1) {
                val idx = srcPos.toInt()
                val frac = srcPos - idx
                val s1 = work[idx].toInt()
                val s2 = work[idx + 1].toInt()
                out[outCount++] = (s1 + frac * (s2 - s1)).roundToInt().toShort()
                srcPos += ratio
            }

            carry = work.last()
            srcPos -= (work.size - 1)
            return if (outCount == out.size) out else out.copyOf(outCount)
        }
    }
}
