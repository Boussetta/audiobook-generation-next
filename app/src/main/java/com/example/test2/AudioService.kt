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
        mediaPlayer = MediaPlayer().apply {
            setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            setOnPreparedListener(this@AudioService)
            setOnErrorListener(this@AudioService)
            setOnCompletionListener(this@AudioService)
        }
        // TODO: Initialize notification for foreground service
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("AudioService", "onStartCommand received action: $action")
        when (action) {
            ACTION_PLAY -> {
                intent.getStringExtra(EXTRA_AUDIO_FILE)?.let {
                    audioFile = it // Now accessible and assignable
                    playAudio()
                } ?: Log.e("AudioService", "Audio file path missing for PLAY action")
            }
            ACTION_PAUSE -> pauseAudio()
            // ACTION_STOP -> stopAudio()
        }
        return START_NOT_STICKY // Or START_STICKY depending on desired behavior
    }

    fun playAudio(filePath: String? = null) {
        filePath?.let {
            audioFile = it
        }
        if (audioFile == null) {
            Log.e("AudioService", "Audio file path is null, cannot play.")
            return
        }

        mediaPlayer?.apply {
            if (isPlaying) {
                // Already playing this or another file, decide behavior.
                // For simplicity, let's allow restarting with the new file or current one.
                // If you want to prevent playing if already playing, return here.
            }
            try {
                reset()
                setDataSource(audioFile)
                prepareAsync() // Prepares the media player in the background
                Log.d("AudioService", "MediaPlayer preparing: $audioFile")
            } catch (e: IOException) {
                Log.e("AudioService", "Error setting data source", e)
                // TODO: Handle error (e.g., notify UI)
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
