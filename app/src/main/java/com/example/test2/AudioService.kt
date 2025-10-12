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
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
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
            VLCMediaPlayer.Event.EndReached -> {
                Log.d("AudioService", "VLC Event: EndReached (Playback finished)")
            }
            VLCMediaPlayer.Event.EncounteredError -> {
                Log.e("AudioService", "VLC Event: EncounteredError")
            }
            VLCMediaPlayer.Event.Opening -> {
                Log.d("AudioService", "VLC Event: Opening")
            }
            VLCMediaPlayer.Event.Buffering -> {
                Log.d("AudioService", "VLC Event: Buffering - ${event.buffering}")
            }
            VLCMediaPlayer.Event.LengthChanged -> {
                actualDuration = event.lengthChanged.toInt()
                vlcMediaPlayer?.volume = 100
                Log.d("AudioService", "VLC Event: LengthChanged - Duration: $actualDuration ms - Volume: ${vlcMediaPlayer?.volume}")
            }
            VLCMediaPlayer.Event.TimeChanged -> {
                // Log.d("AudioService", "VLC Event: TimeChanged - ${event.timeChanged} ms")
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

        val args = ArrayList<String>().apply {
            add("--aout=android_audiotrack")
            add("--audio-time-stretch")

            add("-vv")
        }
        libVLC = LibVLC(this, args)
        vlcMediaPlayer = VLCMediaPlayer(libVLC)
        vlcMediaPlayer?.setEventListener(vlcPlayerListener)
        Log.d("AudioService", "AudioService created, LibVLC initialized with audio options, listener attached.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("AudioService", "onStartCommand received action: $action")
        when (action) {
            ACTION_PLAY -> {
                intent.getStringExtra(EXTRA_AUDIO_FILE)?.let { uriString ->
                    audioFile = uriString
                    playAudio()
                } ?: Log.e("AudioService", "Audio file URI string missing for PLAY action")
            }
            ACTION_PAUSE -> pauseAudio()
            // ACTION_STOP -> stopAudio()
        }
        return START_NOT_STICKY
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

        return fileName
    }

    private fun isRawResourceUri(uri: Uri): Boolean {
        return uri.scheme == "android.resource" && uri.authority == packageName
    }

    fun playAudio() {
        if (audioFile == null) {
            Log.e("AudioService", "Audio file URI string is null, cannot play.")
            return
        }

        // Request audio focus first
        if (!requestAudioFocus()) {
            Log.e("AudioService", "Failed to gain audio focus, cannot play.")
            return
        }

        vlcMediaPlayer?.let { player ->
            if (player.isPlaying) {
                player.stop() // Stop previous playback
            }

            // Close previous AFD if it exists
            currentAfd?.let {
                try {
                    it.close()
                } catch (ioe: IOException) {
                    Log.e("AudioService", "Error closing previous AssetFileDescriptor", ioe)
                }
                currentAfd = null
            }

            try {
                val mediaUri = Uri.parse(audioFile)
                Log.d("AudioService", "Attempting to play URI: $mediaUri")

                // Update current file name
                currentFileName = getFileNameFromUri(mediaUri)

                val media: Media = if (isRawResourceUri(mediaUri)) {
                    // Handle raw resource files (like R.raw.michael)
                    val resourceIdStr = mediaUri.lastPathSegment
                    if (resourceIdStr == null) {
                        Log.e("AudioService", "Could not extract resource ID from URI: $mediaUri")
                        return@let
                    }
                    val resourceId = resourceIdStr.toInt()

                    Log.d("AudioService", "Opening raw resource with ID: $resourceId")
                    currentAfd = resources.openRawResourceFd(resourceId)
                    if (currentAfd == null) {
                        Log.e("AudioService", "AssetFileDescriptor is null for resource ID: $resourceId")
                        return@let
                    }

                    Log.d("AudioService", "AFD created - Length: ${currentAfd!!.length}, StartOffset: ${currentAfd!!.startOffset}")
                    Media(libVLC, currentAfd)
                } else {
                    // Handle external files (content:// URIs from file picker)
                    Log.d("AudioService", "Opening external file: $mediaUri")

                    // Grant URI permission to VLC
                    try {
                        grantUriPermission("org.videolan.vlc", mediaUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (e: Exception) {
                        Log.w("AudioService", "Could not grant URI permission", e)
                    }

                    Media(libVLC, mediaUri)
                }

                player.media = media
                media.release()

                // Set volume
                player.setVolume(70)

                Log.d("AudioService", "Current device volume: ${audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
                Log.d("AudioService", "MediaPlayer attempting to play: $mediaUri")
                Log.d("AudioService", "Player state before play - hasMedia: ${player.hasMedia()}")

                player.play()

                // Check state after play call
                Thread.sleep(70)
                Log.d("AudioService", "Player state after play - isPlaying: ${player.isPlaying}, hasMedia: ${player.hasMedia()}")

            } catch (e: Resources.NotFoundException) {
                Log.e("AudioService", "Resource not found for URI: $audioFile", e)
            } catch (e: NumberFormatException) {
                Log.e("AudioService", "Could not parse resource ID from URI: $audioFile", e)
            } catch (e: Exception) {
                Log.e("AudioService", "Error setting media source for URI: $audioFile", e)
            }
        }
    }

    fun pauseAudio() {
        vlcMediaPlayer?.takeIf { it.isPlaying }?.pause()
        Log.d("AudioService", "LibVLC MediaPlayer paused")
    }

    fun resumeAudio() {
        vlcMediaPlayer?.takeIf { !it.isPlaying && it.hasMedia() }?.play()
        Log.d("AudioService", "LibVLC MediaPlayer resumed")
    }

    fun seekTo(position: Int) {
        vlcMediaPlayer?.time = position.toLong()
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
