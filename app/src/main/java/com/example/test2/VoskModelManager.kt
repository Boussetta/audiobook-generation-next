package com.example.test2

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object VoskModelManager {
    private const val TAG = "VoskModelManager"
    private const val ASSETS_MODEL_PATH = "vosk-model-small-en-us-0.15"
    private const val MODEL_DIR_NAME = "vosk-model"
    
    private val mutex = Mutex()
    private var modelPath: String? = null

    /**
     * Gets the filesystem path to the Vosk model, copying it from assets if needed.
     * This operation is thread-safe and will only copy the model once.
     * 
     * @param context Application context
     * @return Absolute path to the model directory, or null if copy failed
     */
    suspend fun getModelPath(context: Context): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            // Return cached path if already initialized
            modelPath?.let { return@withContext it }

            val modelDir = File(context.filesDir, MODEL_DIR_NAME)
            
            // Check if model already exists
            if (modelDir.exists() && modelDir.isDirectory && isModelValid(modelDir)) {
                Log.d(TAG, "Model already exists at: ${modelDir.absolutePath}")
                modelPath = modelDir.absolutePath
                return@withContext modelPath
            }

            // Model doesn't exist or is invalid, copy from assets
            Log.d(TAG, "Copying model from assets...")
            
            try {
                // Delete existing directory if it's invalid
                if (modelDir.exists()) {
                    modelDir.deleteRecursively()
                }
                
                // Create model directory
                modelDir.mkdirs()
                
                // Copy all files from assets to internal storage
                copyAssetFolder(context, ASSETS_MODEL_PATH, modelDir)
                
                if (isModelValid(modelDir)) {
                    modelPath = modelDir.absolutePath
                    Log.d(TAG, "Model successfully copied to: ${modelDir.absolutePath}")
                    return@withContext modelPath
                } else {
                    Log.e(TAG, "Copied model is invalid")
                    modelDir.deleteRecursively()
                    return@withContext null
                }
                
            } catch (e: Exception) {
                Log.e(TAG, "Error copying model from assets", e)
                return@withContext null
            }
        }
    }

    /**
     * Validates that the model directory contains required files
     */
    private fun isModelValid(modelDir: File): Boolean {
        // Vosk models typically contain these files
        val requiredFiles = listOf("am/final.mdl", "conf/model.conf")
        return requiredFiles.all { relativePath ->
            val file = File(modelDir, relativePath)
            file.exists() && file.isFile
        }
    }

    /**
     * Recursively copies a folder from assets to the filesystem
     */
    private fun copyAssetFolder(context: Context, assetPath: String, destDir: File) {
        val assets = context.assets
        
        try {
            val files = assets.list(assetPath) ?: emptyArray()
            
            if (files.isEmpty()) {
                // It's a file, copy it
                copyAssetFile(context, assetPath, File(destDir.parent, destDir.name))
            } else {
                // It's a folder, create it and recurse
                destDir.mkdirs()
                for (file in files) {
                    val assetFilePath = "$assetPath/$file"
                    val destFile = File(destDir, file)
                    
                    val subFiles = try {
                        assets.list(assetFilePath)
                    } catch (e: Exception) {
                        null
                    }
                    
                    if (subFiles != null && subFiles.isNotEmpty()) {
                        // It's a subdirectory
                        copyAssetFolder(context, assetFilePath, destFile)
                    } else {
                        // It's a file
                        copyAssetFile(context, assetFilePath, destFile)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error copying asset folder: $assetPath", e)
            throw e
        }
    }

    /**
     * Copies a single file from assets to the filesystem
     */
    private fun copyAssetFile(context: Context, assetPath: String, destFile: File) {
        try {
            destFile.parentFile?.mkdirs()
            
            context.assets.open(assetPath).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            Log.d(TAG, "Copied asset file: $assetPath -> ${destFile.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Error copying asset file: $assetPath", e)
            throw e
        }
    }
}
