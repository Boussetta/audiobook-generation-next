package com.example.test2

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor // Added
import android.content.res.Resources // Added
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.IBinder

import android.util.Log
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VLCMediaPlayer // Alias for clarity
import java.io.IOException // Added

class AudioService : Service() {

    private var vlcMediaPlayer: VLCMediaPlayer? = null
    private var libVLC: LibVLC? = null
    private val binder = AudioBinder()
    var audioFile: String? = null // This will be the URI String e.g., "android.resource://..."
    private var actualDuration: Int = 0
    private var currentAfd: AssetFileDescriptor? = null // Keep reference to current AFD
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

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

                vlcMediaPlayer?.volume = 100 // Ensure volume is set
                Log.d("AudioService", "VLC Event: Playing - Current Volume after trying to set again: ${vlcMediaPlayer?.volume}")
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
                vlcMediaPlayer?.volume = 100 // Also ensure volume when length is known
                Log.d("AudioService", "VLC Event: LengthChanged - New duration: $actualDuration ms - Current Volume: ${vlcMediaPlayer?.volume}")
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
            add("--aout=android_audiotrack") // Changed from opensles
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
                val resourceIdStr = mediaUri.lastPathSegment
                if (resourceIdStr == null) {
                    Log.e("AudioService", "Could not extract resource ID from URI: $mediaUri")
                    return@let
                }
                val resourceId = resourceIdStr.toInt()

                Log.d("AudioService", "Attempting to open AFD for resource ID: $resourceId from URI: $mediaUri")
                currentAfd = resources.openRawResourceFd(resourceId)
                if (currentAfd == null) {
                    Log.e("AudioService", "AssetFileDescriptor is null for resource ID: $resourceId (URI: $mediaUri)")
                    return@let
                }

                Log.d("AudioService", "AFD created successfully - Length: ${currentAfd!!.length}, StartOffset: ${currentAfd!!.startOffset}")

                val media = Media(libVLC, currentAfd)
                player.media = media
                media.release()

                // Ensure audio is enabled and volume is set
                player.setVolume(70) // Set volume to maximum

                Log.d("AudioService", "Current device volume: ${audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")

                Log.d("AudioService", "LibVLC MediaPlayer attempting to play with AFD for resource ID: $resourceId (URI: $mediaUri)")
                Log.d("AudioService", "Player state before play - hasMedia: ${player.hasMedia()}")
                player.play()

                // Check state after play call
                Thread.sleep(70) // Give it a moment
                Log.d("AudioService", "Player state after play - isPlaying: ${player.isPlaying}, hasMedia: ${player.hasMedia()}")

            } catch (e: Resources.NotFoundException) {
                Log.e("AudioService", "Resource not found for URI: $audioFile", e)
            } catch (e: NumberFormatException) {
                Log.e("AudioService", "Could not parse resource ID from URI: $audioFile", e)
            } catch (e: Exception) {
                Log.e("AudioService", "Error setting media source with AFD for URI: $audioFile", e)
            }
        }
    }

    fun pauseAudio() {
        mediaPlayer?.takeIf { it.isPlaying }?.pause()
        Log.d("AudioService", "MediaPlayer paused")
        // TODO: Update notification and stop foreground if necessary
    }

    fun resumeAudio() {
        mediaPlayer?.takeIf { !it.isPlaying }?.start()
        Log.d("AudioService", "MediaPlayer resumed")
        // TODO: Update notification
    }

    fun seekTo(position: Int) {
        mediaPlayer?.seekTo(position)
    }

    val isPlaying: Boolean
        get() = mediaPlayer?.isPlaying ?: false

    val currentPosition: Int
        get() = mediaPlayer?.currentPosition ?: 0

    val duration: Int
        get() = mediaPlayer?.duration ?: 0


    override fun onBind(intent: Intent): IBinder = binder

    override fun onUnbind(intent: Intent?): Boolean {
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
        mediaPlayer = null
        Log.d("AudioService", "AudioService destroyed")
        // TODO: Stop foreground service and remove notification
    }

    // MediaPlayer Listeners
    override fun onPrepared(mp: MediaPlayer?) {
        mp?.start()
        Log.d("AudioService", "MediaPlayer prepared and started")
        // TODO: Notify UI about playback started, update notification
        // TODO: Start foreground service with notification here
    }

    override fun onCompletion(mp: MediaPlayer?) {
        Log.d("AudioService", "MediaPlayer playback completed")
        // TODO: Notify UI, handle playback completion (e.g., play next, stop service)
        // TODO: Potentially stop foreground service
    }

    override fun onError(mp: MediaPlayer?, what: Int, extra: Int): Boolean {
        Log.e("AudioService", "MediaPlayer error: what $what, extra $extra")
        // TODO: Notify UI about error, reset MediaPlayer
        return true // Indicates we've handled the error
    }
}
