package com.example.test2

import android.content.Context
import android.net.Uri
import android.os.Process
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.math.roundToLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.isActive

data class TimedWord(
    val word: String,
    val startMs: Long,
    val endMs: Long,
    val conf: Float? = null
)

data class CaptionLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<TimedWord>
)

sealed class TranscriptionResult {
    data class Success(val transcript: String, val lines: List<CaptionLine>) : TranscriptionResult()
    data class Error(val message: String) : TranscriptionResult()
}

object VoskTranscriber {
    private const val TAG = "VoskTranscriber"
    private const val TARGET_SAMPLE_RATE = 16000.0f

    /**
     * Caption-line based transcription (fast UI, long files safe).
     *
     * @param startAtMs start transcribing near this time (used when user seeks far)
     * @param playbackMsProvider provides current VLC playback time (ms). Used to throttle.
     * @param maxAheadMs do not transcribe more than this ahead of playback (prevents VLC lag)
     * @param onLineAppended callback for incremental caption lines (on Main thread)
     */
    suspend fun transcribeAudio(
        context: Context,
        audioUri: Uri,
        startAtMs: Long = 0L,
        playbackMsProvider: (() -> Long)? = null,
        maxAheadMs: Long = 45_000L,
        onLineAppended: (suspend (CaptionLine) -> Unit)? = null
    ): TranscriptionResult = withContext(Dispatchers.IO) {

        // ✅ Reduce impact on playback
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) } catch (_: Exception) {}

        var model: Model? = null
        var recognizer: Recognizer? = null

        try {
            val modelPath = VoskModelManager.getModelPath(context)
            if (modelPath.isNullOrBlank()) {
                return@withContext TranscriptionResult.Error("Failed to load speech model")
            }

            model = Model(modelPath)
            recognizer = Recognizer(model, TARGET_SAMPLE_RATE).apply {
                setWords(true)
                setPartialWords(false)
            }

            val lines = mutableListOf<CaptionLine>()

            suspend fun throttleIfTooFarAhead(latestTranscribedMs: Long) {
                val provider = playbackMsProvider ?: return
                while (coroutineContext.isActive && latestTranscribedMs > provider.invoke() + maxAheadMs) {
                    delay(200)
                }
            }

            val audioSequence = AudioDecodeUtils.decodeAudioToSequence(
                context = context,
                audioUri = audioUri,
                startTimeMs = startAtMs
            )

            for (pcmChunk in audioSequence) {
                if (!coroutineContext.isActive) {
                    Log.d(TAG, "Cancelled: stopping transcription loop")
                    break
                }

                val gotSegment = recognizer.acceptWaveForm(pcmChunk, pcmChunk.size)
                if (gotSegment) {
                    val json = recognizer.result
                    val line = parseCaptionLine(json, timeOffsetMs = startAtMs)
                    if (line != null) {
                        lines.add(line)

                        if (onLineAppended != null) {
                            withContext(Dispatchers.Main) { onLineAppended.invoke(line) }
                        }

                        throttleIfTooFarAhead(line.endMs)
                    }
                }
            }

            if (!coroutineContext.isActive) {
                if (lines.isEmpty()) return@withContext TranscriptionResult.Error("Cancelled")
                val ordered = lines.sortedBy { it.startMs }
                return@withContext TranscriptionResult.Success(
                    transcript = ordered.joinToString(" ") { it.text }.trim(),
                    lines = ordered
                )
            }

            // Flush last
            val finalJson = recognizer.finalResult
            parseCaptionLine(finalJson, timeOffsetMs = startAtMs)?.let { last ->
                lines.add(last)
                if (onLineAppended != null) {
                    withContext(Dispatchers.Main) { onLineAppended.invoke(last) }
                }
            }

            if (lines.isEmpty()) {
                return@withContext TranscriptionResult.Error("No speech detected in audio")
            }

            val ordered = lines.sortedBy { it.startMs }
            val transcript = ordered.joinToString(" ") { it.text }.trim()
            return@withContext TranscriptionResult.Success(transcript, ordered)

        } catch (e: Exception) {
            Log.e(TAG, "Transcription error", e)
            return@withContext TranscriptionResult.Error("Transcription failed: ${e.message}")
        } finally {
            try { recognizer?.close() } catch (_: Exception) {}
            try { model?.close() } catch (_: Exception) {}
        }
    }

    private fun parseCaptionLine(jsonString: String, timeOffsetMs: Long): CaptionLine? {
        return try {
            val obj = JSONObject(jsonString)
            val arr: JSONArray = obj.optJSONArray("result") ?: return null
            if (arr.length() == 0) return null

            val words = ArrayList<TimedWord>(arr.length())
            for (i in 0 until arr.length()) {
                val w = arr.optJSONObject(i) ?: continue
                val word = w.optString("word", "").trim()
                if (word.isBlank()) continue

                val startS = w.optDouble("start", -1.0)
                val endS = w.optDouble("end", -1.0)
                if (startS < 0 || endS < 0) continue

                val confD = w.optDouble("conf", Double.NaN)
                val conf = if (confD.isNaN()) null else confD.toFloat()

                words.add(
                    TimedWord(
                        word = word,
                        startMs = (startS * 1000.0).roundToLong() + timeOffsetMs,
                        endMs = (endS * 1000.0).roundToLong() + timeOffsetMs,
                        conf = conf
                    )
                )
            }

            if (words.isEmpty()) return null
            words.sortBy { it.startMs }

            val text = obj.optString("text", "").trim()
            val safeText = if (text.isBlank()) words.joinToString(" ") { it.word } else text

            CaptionLine(
                startMs = words.first().startMs,
                endMs = words.last().endMs,
                text = safeText,
                words = words
            )
        } catch (_: Exception) {
            null
        }
    }
}
