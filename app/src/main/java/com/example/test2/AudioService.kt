package com.example.test2

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.content.res.Resources
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VLCMediaPlayer
import java.io.IOException

class AudioService : Service() {

    private var vlcMediaPlayer: VLCMediaPlayer? = null
    private var libVLC: LibVLC? = null
    private val binder = AudioBinder()
    var audioFile: String? = null
    private var actualDuration: Int = 0
    private var currentAfd: AssetFileDescriptor? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var currentFileName: String? = null

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val initMutex = Mutex()
    private var isInitialized = false

    companion object {
        const val ACTION_PLAY = "com.example.test2.ACTION_PLAY"
        const val ACTION_PAUSE = "com.example.test2.ACTION_PAUSE"
        const val ACTION_STOP = "com.example.test2.ACTION_STOP"
        const val EXTRA_AUDIO_FILE = "com.example.test2.EXTRA_AUDIO_FILE"
    }

    private fun requestAudioFocus(): Boolean {
        audioManager?.let { am ->
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()

                audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(audioAttributes)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener { focusChange ->
                        Log.d("AudioService", "Audio focus changed: $focusChange")
                    }
                    .build()

                val result = am.requestAudioFocus(audioFocusRequest!!)
                Log.d("AudioService", "Audio focus request result: $result")
                result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                val result = am.requestAudioFocus(
                    { focusChange -> Log.d("AudioService", "Audio focus changed: $focusChange") },
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
                Log.d("AudioService", "Audio focus request result (legacy): $result")
                result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }
        return false
    }

    private fun releaseAudioFocus() {
        audioManager?.let { am ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus { }
            }
        }
    }

    inner class AudioBinder : Binder() {
        fun getService(): AudioService = this@AudioService
    }

    private val vlcPlayerListener = VLCMediaPlayer.EventListener { event ->
        when (event.type) {
            VLCMediaPlayer.Event.Playing -> {
                vlcMediaPlayer?.volume = 100
                Log.d("AudioService", "VLC Event: Playing - Volume: ${vlcMediaPlayer?.volume}")
            }
            VLCMediaPlayer.Event.Paused -> {
                Log.d("AudioService", "VLC Event: Paused")
            }
            VLCMediaPlayer.Event.Stopped -> {
                Log.d("AudioService", "VLC Event: Stopped")
            }
            VLCMediaPlayer.Event.TimeChanged -> {
                // Log.d("AudioService", "VLC Event: TimeChanged - ${event.timeChanged} ms")
            }
            VLCMediaPlayer.Event.LengthChanged -> {
                actualDuration = event.lengthChanged.toInt()
                vlcMediaPlayer?.volume = 100
                Log.d("AudioService", "VLC Event: LengthChanged - Duration: $actualDuration ms - Volume: ${vlcMediaPlayer?.volume}")
            }
            VLCMediaPlayer.Event.MediaChanged -> {
                Log.d("AudioService", "VLC Event: MediaChanged")
            }
            VLCMediaPlayer.Event.ESAdded -> {
                Log.d("AudioService", "VLC Event: ESAdded - Track added")
            }
            VLCMediaPlayer.Event.ESDeleted -> {
                Log.d("AudioService", "VLC Event: ESDeleted - Track deleted")
            }
            else -> {
                Log.d("AudioService", "VLC Event: ${event.type}")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Initialize AudioManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Initialize LibVLC asynchronously
        serviceScope.launch {
            initPlayer()
        }
        Log.d("AudioService", "AudioService created, async initialization started.")
    }

    private suspend fun initPlayer() {
        if (isInitialized) return
        initMutex.withLock {
            if (isInitialized) return
            try {
                withContext(Dispatchers.IO) {
                    Log.d("AudioService", "Initializing LibVLC on background thread...")
                    val args = ArrayList<String>().apply {
                        add("--aout=android_audiotrack")
                        add("--audio-time-stretch")
                        add("-vv")
                    }
                    libVLC = LibVLC(this@AudioService, args)
                    vlcMediaPlayer = VLCMediaPlayer(libVLC)
                    vlcMediaPlayer?.setEventListener(vlcPlayerListener)
                    Log.d("AudioService", "LibVLC initialized successfully")
                }
                isInitialized = true
            } catch (e: Exception) {
                Log.e("AudioService", "Error initializing LibVLC", e)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("AudioService", "onStartCommand received action: $action")
        when (action) {
            ACTION_PLAY -> {
                intent.getStringExtra(EXTRA_AUDIO_FILE)?.let { uriString ->
                    Log.d("AudioService", "Received audio file URI: $uriString")
                    audioFile = uriString
                    playAudio()
                } ?: Log.e("AudioService", "Audio file URI string missing for PLAY action")
            }
            ACTION_PAUSE -> pauseAudio()
        }
        // Changed from START_NOT_STICKY to START_STICKY
        // This ensures the service will be restarted if killed by system
        return START_STICKY
    }

    private fun getFileNameFromUri(uri: Uri): String {
        var fileName = "Unknown Audio"

        try {
            // Try to get filename from content resolver
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val displayNameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (displayNameIndex != -1) {
                        cursor.getString(displayNameIndex)?.let {
                            fileName = it
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("AudioService", "Error getting filename from URI", e)
            // Fallback: extract from URI path
            uri.lastPathSegment?.let { segment ->
                fileName = segment
            }
        }

        Log.d("AudioService", "Extracted filename: $fileName")
        return fileName
    }

    private fun getFilePathFromUri(uri: Uri): String? {
        // Try to get the actual file path from content URI
        return when (uri.scheme) {
            "file" -> uri.path
            "content" -> {
                try {
                    // Try to get the _data column
                    contentResolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns.DATA), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val columnIndex = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                            if (columnIndex != -1) {
                                return cursor.getString(columnIndex)
                            }
                        }
                    }

                    // If that didn't work, try to get the path from the URI itself
                    val path = uri.path
                    if (path != null && path.startsWith("/storage/")) {
                        return path
                    }

                    null
                } catch (e: Exception) {
                    Log.e("AudioService", "Error getting file path from URI", e)
                    null
                }
            }
            else -> null
        }
    }

    private fun isRawResourceUri(uri: Uri): Boolean {
        return uri.scheme == "android.resource" && uri.authority == packageName
    }

    fun playAudio() {
        if (audioFile == null) {
            Log.e("AudioService", "Audio file URI string is null, cannot play.")
            return
        }

        serviceScope.launch {
            // Ensure player is initialized before proceeding
            initPlayer()

            if (!isInitialized || vlcMediaPlayer == null) {
                Log.e("AudioService", "Player failed to initialize, cannot play.")
                return@launch
            }

            // Request audio focus first
            if (!requestAudioFocus()) {
                Log.e("AudioService", "Failed to gain audio focus, cannot play.")
                return@launch
            }

            withContext(Dispatchers.IO) {
                vlcMediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        Log.d("AudioService", "Stopping previous playback")
                        player.stop()
                    }

                    // Close previous AFD if it exists
                    currentAfd?.let {
                        try {
                            it.close()
                            Log.d("AudioService", "Closed previous AssetFileDescriptor")
                        } catch (ioe: IOException) {
                            Log.e("AudioService", "Error closing previous AssetFileDescriptor", ioe)
                        }
                        currentAfd = null
                    }

                    try {
                        val mediaUri = Uri.parse(audioFile)
                        Log.d("AudioService", "Parsed URI: $mediaUri")
                        Log.d("AudioService", "URI Scheme: ${mediaUri.scheme}, Authority: ${mediaUri.authority}")

                        // Update current file name
                        currentFileName = getFileNameFromUri(mediaUri)
                        Log.d("AudioService", "Current file name set to: $currentFileName")

                        val media: Media?
                        if (isRawResourceUri(mediaUri)) {
                            // Handle raw resource files
                            Log.d("AudioService", "Processing as raw resource")
                            val resourceIdStr = mediaUri.lastPathSegment
                            if (resourceIdStr == null) {
                                Log.e("AudioService", "Could not extract resource ID from URI: $mediaUri")
                                return@withContext
                            }
                            val resourceId = resourceIdStr.toInt()

                            Log.d("AudioService", "Opening raw resource with ID: $resourceId")
                            currentAfd = resources.openRawResourceFd(resourceId)
                            if (currentAfd == null) {
                                Log.e("AudioService", "AssetFileDescriptor is null for resource ID: $resourceId")
                                return@withContext
                            }

                            Log.d("AudioService", "AFD created - Length: ${currentAfd!!.length}, StartOffset: ${currentAfd!!.startOffset}")
                            media = Media(libVLC, currentAfd)
                        } else {
                            // Handle external files (content:// URIs)
                            Log.d("AudioService", "Processing as external content URI")

                            // Take persistable URI permission
                            try {
                                contentResolver.takePersistableUriPermission(
                                    mediaUri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                                Log.d("AudioService", "Took persistable URI permission")
                            } catch (e: SecurityException) {
                                Log.w("AudioService", "Could not take persistable permission, continuing anyway", e)
                            }

                            // Verify we can access the URI
                            try {
                                val inputStream = contentResolver.openInputStream(mediaUri)
                                if (inputStream == null) {
                                    Log.e("AudioService", "Cannot open input stream for URI: $mediaUri")
                                    return@withContext
                                }
                                inputStream.close()
                                Log.d("AudioService", "Successfully verified URI access")
                            } catch (e: Exception) {
                                Log.e("AudioService", "Error verifying URI access", e)
                                return@withContext
                            }

                            // Get the actual file path if possible
                            val filePath = getFilePathFromUri(mediaUri)
                            if (filePath != null) {
                                Log.d("AudioService", "Using file path: $filePath")
                                media = Media(libVLC, filePath)
                            } else {
                                // Use AssetFileDescriptor for content URIs
                                Log.d("AudioService", "Using AssetFileDescriptor for content URI")
                                try {
                                    currentAfd = contentResolver.openAssetFileDescriptor(mediaUri, "r")
                                    if (currentAfd == null) {
                                        Log.e("AudioService", "AssetFileDescriptor is null for URI: $mediaUri")
                                        return@withContext
                                    }
                                    Log.d("AudioService", "AFD created - Length: ${currentAfd!!.length}, StartOffset: ${currentAfd!!.startOffset}")
                                    media = Media(libVLC, currentAfd)
                                } catch (e: Exception) {
                                    Log.e("AudioService", "Error creating AssetFileDescriptor", e)
                                    return@withContext
                                }
                            }
                        }

                        if (media != null) {
                            Log.d("AudioService", "Setting media to player")
                            player.media = media
                            media.release()

                            // Set volume
                            player.setVolume(100)

                            Log.d("AudioService", "Current device volume: ${audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
                            Log.d("AudioService", "Player state before play - hasMedia: ${player.hasMedia()}")

                            player.play()

                            // Check state after play call
                            Log.d("AudioService", "Player state after play - isPlaying: ${player.isPlaying}, hasMedia: ${player.hasMedia()}, time: ${player.time}")
                        }

                    } catch (e: Resources.NotFoundException) {
                        Log.e("AudioService", "Resource not found for URI: $audioFile", e)
                    } catch (e: NumberFormatException) {
                        Log.e("AudioService", "Could not parse resource ID from URI: $audioFile", e)
                    } catch (e: Exception) {
                        Log.e("AudioService", "Error setting media source for URI: $audioFile", e)
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    fun pauseAudio() {
        vlcMediaPlayer?.takeIf { it.isPlaying }?.pause()
        Log.d("AudioService", "LibVLC MediaPlayer paused")
    }

    fun resumeAudio() {
        Log.d("AudioService", "resumeAudio called. isPlaying: ${vlcMediaPlayer?.isPlaying}, hasMedia: ${vlcMediaPlayer?.hasMedia()}")
        vlcMediaPlayer?.takeIf { !it.isPlaying && it.hasMedia() }?.play()
        Log.d("AudioService", "LibVLC MediaPlayer resumed")
    }

    fun seekTo(position: Int) {
        Log.d("AudioService", "seekTo called with position: $position. Current duration: $actualDuration")
        if (vlcMediaPlayer == null) {
            Log.e("AudioService", "vlcMediaPlayer is null in seekTo")
            return
        }
        vlcMediaPlayer?.time = position.toLong()
        Log.d("AudioService", "Seeked to position: $position")
    }

    val isPlaying: Boolean
        get() = vlcMediaPlayer?.isPlaying ?: false

    val currentPosition: Int
        get() = vlcMediaPlayer?.time?.toInt() ?: 0

    val duration: Int
        get() = actualDuration

    fun getCurrentFileName(): String? = currentFileName

    override fun onBind(intent: Intent): IBinder = binder

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel() // Cancel all coroutines

        // Release audio focus
        releaseAudioFocus()

        vlcMediaPlayer?.apply {
            stop()
            setEventListener(null)
            release()
        }
        vlcMediaPlayer = null

        // Close AFD when service is destroyed
        currentAfd?.let {
            try {
                it.close()
            } catch (ioe: IOException) {
                Log.e("AudioService", "Error closing AssetFileDescriptor on destroy", ioe)
            }
        }
        currentAfd = null

        libVLC?.release()
        libVLC = null
        Log.d("AudioService", "AudioService destroyed, LibVLC resources released")
    }
}