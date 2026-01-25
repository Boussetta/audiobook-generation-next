package com.example.test2

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

sealed class TranscriptionResult {
    data class Success(val transcript: String) : TranscriptionResult()
    data class Error(val message: String) : TranscriptionResult()
}

object VoskTranscriber {
    private const val TAG = "VoskTranscriber"

    /**
     * Transcribes audio file to text using Vosk.
     *
     */
    suspend fun transcribeAudio(
        context: Context,
        audioUri: Uri,
        onPartial: (suspend (String) -> Unit)? = null
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        var model: Model? = null
        var recognizer: Recognizer? = null

        try {
            val modelPath = VoskModelManager.getModelPath(context)
            if (modelPath.isNullOrBlank()) {
                Log.e(TAG, "Model path is null/blank")
                return@withContext TranscriptionResult.Error("Failed to load speech model")
            }

            Log.d(TAG, "Loading Vosk model from: $modelPath")
            model = Model(modelPath)
            Log.d(TAG, "Model loaded successfully")

            recognizer = Recognizer(model, 16000.0f)
            Log.d(TAG, "Recognizer created (sampleRate=16000.0)")

            Log.d(TAG, "Starting audio decoding and transcription...")
            val audioSequence = AudioDecodeUtils.decodeAudioToSequence(context, audioUri)

            var chunkCount = 0
            var lastPartialEmitted = ""

            for (pcmChunk in audioSequence) {
                chunkCount++

                // Feed PCM to recognizer
                recognizer.acceptWaveForm(pcmChunk, pcmChunk.size)

                // Emit partial occasionally
                if (chunkCount % 10 == 0 && onPartial != null) {
                    val partialJson = recognizer.partialResult
                    val partialText = try {
                        JSONObject(partialJson).optString("partial", "").trim()
                    } catch (_: Exception) {
                        ""
                    }

                    if (partialText.isNotEmpty() && partialText != lastPartialEmitted) {
                        lastPartialEmitted = partialText
                        Log.d(TAG, "Partial result ($chunkCount chunks): $partialText")

                        // ✅ Update UI safely on Main thread
                        withContext(Dispatchers.Main) {
                            onPartial.invoke(partialText)
                        }
                    }
                }
            }

            Log.d(TAG, "Processed $chunkCount audio chunks")

            val finalJson = recognizer.finalResult
            Log.d(TAG, "Final result JSON: $finalJson")

            val transcript = extractTranscriptFromJson(finalJson)
            if (transcript.isBlank()) {
                Log.w(TAG, "Empty transcript")
                return@withContext TranscriptionResult.Error("No speech detected in audio")
            }

            return@withContext TranscriptionResult.Success(transcript)

        } catch (e: Exception) {
            Log.e(TAG, "Error during transcription", e)
            return@withContext TranscriptionResult.Error("Transcription failed: ${e.message}")
        } finally {
            try { recognizer?.close() } catch (e: Exception) { Log.w(TAG, "Error closing recognizer", e) }
            try { model?.close() } catch (e: Exception) { Log.w(TAG, "Error closing model", e) }
            Log.d(TAG, "Resources cleaned up")
        }
    }

    private fun extractTranscriptFromJson(jsonString: String): String {
        return try {
            JSONObject(jsonString).optString("text", "").trim()
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing final JSON", e)
            ""
        }
    }
}
