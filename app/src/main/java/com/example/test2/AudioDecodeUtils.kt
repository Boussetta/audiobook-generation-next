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
    private const val CHUNK_SIZE = 8192 // bytes per chunk for streaming

    /**
     * Decodes audio from Uri to PCM 16-bit mono 16kHz format.
     * Yields chunks of PCM data for streaming processing.
     * 
     * @param context Application context
     * @param audioUri Uri of the audio file
     * @return Sequence of PCM byte arrays (16-bit little-endian mono 16kHz)
     */
    suspend fun decodeAudioToSequence(
        context: Context,
        audioUri: Uri
    ): Sequence<ByteArray> = sequence {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        
        try {
            // Set data source
            extractor.setDataSource(context, audioUri, null)
            
            // Find audio track
            val trackIndex = findAudioTrack(extractor)
            if (trackIndex < 0) {
                Log.e(TAG, "No audio track found in file")
                return@sequence
            }
            
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            
            // Get audio properties
            val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            
            Log.d(TAG, "Audio format: mime=$mime, sampleRate=$sampleRate, channels=$channelCount")
            
            // Create and configure decoder
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            
            val pcmBuffer = mutableListOf<Short>()
            
            while (!outputDone) {
                // Feed input to decoder
                if (!inputDone) {
                    val inputBufferId = codec.dequeueInputBuffer(10000)
                    if (inputBufferId >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputBufferId)
                        inputBuffer?.clear()
                        
                        val sampleSize = extractor.readSampleData(inputBuffer!!, 0)
                        
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inputBufferId, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val presentationTimeUs = extractor.sampleTime
                            codec.queueInputBuffer(inputBufferId, 0, sampleSize, presentationTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }
                
                // Get output from decoder
                val outputBufferId = codec.dequeueOutputBuffer(bufferInfo, 10000)
                
                when {
                    outputBufferId >= 0 -> {
                        val outputBuffer = codec.getOutputBuffer(outputBufferId)
                        
                        if (bufferInfo.size > 0 && outputBuffer != null) {
                            // Convert to 16-bit samples
                            outputBuffer.position(bufferInfo.offset)
                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            
                            val samples = convertToShortArray(outputBuffer)
                            
                            // Convert channels and resample
                            val processedSamples = processAudioSamples(
                                samples,
                                channelCount,
                                sampleRate,
                                TARGET_CHANNELS,
                                TARGET_SAMPLE_RATE
                            )
                            
                            pcmBuffer.addAll(processedSamples.toList())
                            
                            // Yield chunks when we have enough data
                            while (pcmBuffer.size >= CHUNK_SIZE / 2) { // Divide by 2 because each short is 2 bytes
                                val chunk = pcmBuffer.take(CHUNK_SIZE / 2)
                                pcmBuffer.subList(0, CHUNK_SIZE / 2).clear()
                                yield(convertShortArrayToByteArray(chunk.toShortArray()))
                            }
                        }
                        
                        codec.releaseOutputBuffer(outputBufferId, false)
                        
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                            
                            // Yield remaining data
                            if (pcmBuffer.isNotEmpty()) {
                                yield(convertShortArrayToByteArray(pcmBuffer.toShortArray()))
                            }
                        }
                    }
                    outputBufferId == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFormat = codec.outputFormat
                        Log.d(TAG, "Output format changed: $newFormat")
                    }
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error decoding audio", e)
        } finally {
            codec?.stop()
            codec?.release()
            extractor.release()
        }
    }

    /**
     * Finds the first audio track in the media file
     */
    private fun findAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                return i
            }
        }
        return -1
    }

    /**
     * Converts ByteBuffer to ShortArray
     */
    private fun convertToShortArray(buffer: ByteBuffer): ShortArray {
        val byteArray = ByteArray(buffer.remaining())
        buffer.get(byteArray)
        
        val shortBuffer = ByteBuffer.wrap(byteArray).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val shortArray = ShortArray(shortBuffer.remaining())
        shortBuffer.get(shortArray)
        
        return shortArray
    }

    /**
     * Converts ShortArray to ByteArray (little-endian)
     */
    private fun convertShortArrayToByteArray(samples: ShortArray): ByteArray {
        val byteBuffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { byteBuffer.putShort(it) }
        return byteBuffer.array()
    }

    /**
     * Processes audio: converts channels and resamples to target format
     */
    private fun processAudioSamples(
        samples: ShortArray,
        inputChannels: Int,
        inputSampleRate: Int,
        targetChannels: Int,
        targetSampleRate: Int
    ): ShortArray {
        // First convert channels
        var processed = if (inputChannels != targetChannels) {
            convertToMono(samples, inputChannels)
        } else {
            samples
        }
        
        // Then resample if needed
        if (inputSampleRate != targetSampleRate) {
            processed = resample(processed, inputSampleRate, targetSampleRate)
        }
        
        return processed
    }

    /**
     * Converts multi-channel audio to mono by averaging channels
     */
    private fun convertToMono(samples: ShortArray, channels: Int): ShortArray {
        if (channels == 1) return samples
        
        val monoSamples = ShortArray(samples.size / channels)
        
        for (i in monoSamples.indices) {
            var sum = 0
            for (ch in 0 until channels) {
                sum += samples[i * channels + ch]
            }
            monoSamples[i] = (sum / channels).toShort()
        }
        
        return monoSamples
    }

    /**
     * Resamples audio using linear interpolation
     */
    private fun resample(samples: ShortArray, inputRate: Int, outputRate: Int): ShortArray {
        if (inputRate == outputRate) return samples
        
        val ratio = inputRate.toDouble() / outputRate.toDouble()
        val outputLength = (samples.size / ratio).roundToInt()
        val resampled = ShortArray(outputLength)
        
        for (i in resampled.indices) {
            val srcPos = i * ratio
            val srcIndex = srcPos.toInt()
            
            if (srcIndex >= samples.size - 1) {
                resampled[i] = samples[samples.size - 1]
            } else {
                val frac = srcPos - srcIndex
                val sample1 = samples[srcIndex].toInt()
                val sample2 = samples[srcIndex + 1].toInt()
                resampled[i] = (sample1 + frac * (sample2 - sample1)).roundToInt().toShort()
            }
        }
        
        return resampled
    }
}
