package com.example.test2

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.test2.ui.theme.Test2Theme
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {

    private var audioService: AudioService? = null
    private var isServiceBound by mutableStateOf(false)
    private var hasAudioPermission by mutableStateOf(false)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            val binder = service as AudioService.AudioBinder
            audioService = binder.getService()
            isServiceBound = true
            Log.d("MainActivity", "AudioService connected")
        }

        override fun onServiceDisconnected(arg0: ComponentName) {
            audioService = null
            isServiceBound = false
            Log.d("MainActivity", "AudioService disconnected")
        }
    }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                Log.d("MainActivity", "Audio permission granted")
                hasAudioPermission = true
            } else {
                Log.e("MainActivity", "Audio permission denied")
                hasAudioPermission = false
            }
        }

    private fun checkAndRequestAudioPermission() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        when {
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED -> {
                Log.d("MainActivity", "Audio permission already granted")
                hasAudioPermission = true
            }
            shouldShowRequestPermissionRationale(permission) -> {
                Log.d("MainActivity", "Showing permission rationale, then requesting")
                requestPermissionLauncher.launch(permission)
            }
            else -> {
                Log.d("MainActivity", "Requesting audio permission")
                requestPermissionLauncher.launch(permission)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        checkAndRequestAudioPermission()

        setContent {
            Test2Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.White
                ) {
                    AudiobookPlayer(
                        audioService = audioService,
                        isServiceBound = isServiceBound,
                        hasAudioPermission = hasAudioPermission,
                        onRequestPermission = { checkAndRequestAudioPermission() }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Intent(this, AudioService::class.java).also { intent ->
            bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
        Log.d("MainActivity", "Attempting to bind AudioService")
    }

    override fun onStop() {
        super.onStop()
        if (isServiceBound) {
            unbindService(connection)
            isServiceBound = false
            Log.d("MainActivity", "AudioService unbound")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookPlayer(
    modifier: Modifier = Modifier,
    audioService: AudioService?,
    isServiceBound: Boolean,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    

    var currentPlaybackPosition by remember { mutableStateOf(0) }
    var totalDuration by remember { mutableStateOf(0) }
    var isPlayingState by remember { mutableStateOf(audioService?.isPlaying ?: false) }
    var audioFileName by remember { mutableStateOf("Audio File") }

    // Get audio file name from service
    LaunchedEffect(audioService) {
        audioService?.let { service ->
            // You'll need to add a method to your AudioService to get the current file name
            // audioFileName = service.getCurrentFileName() ?: "Audio File"
            audioFileName = "michael" // For now, using the file name from R.raw.michael
        }
    }

    LaunchedEffect(audioService?.isPlaying) {
        isPlayingState = audioService?.isPlaying ?: false
    }

    // Optimized position update - reduced frequency to improve performance
    LaunchedEffect(isServiceBound, isPlayingState) {
        while (isServiceBound && isPlayingState && audioService != null) {
            currentPlaybackPosition = audioService.currentPosition
            totalDuration = audioService.duration
            delay(500) // Reduced from 1000ms to 500ms for smoother updates
        }
        if(isServiceBound && audioService != null && !isPlayingState) {
            currentPlaybackPosition = audioService.currentPosition
            totalDuration = audioService.duration
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 24.dp) // Add top padding to account for status bar
    ) {
        // Main Content - removed TopAppBar
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            if (!hasAudioPermission) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFF5F5F5)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Audio Permission Required",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = Color.Black
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onRequestPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Black
                            )
                        ) {
                            Text("Grant Permission", color = Color.White)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (isServiceBound && audioService != null && hasAudioPermission) {
            Button(onClick = {
                if (audioService.isPlaying) {
                    audioService.pauseAudio()
                } else {
                    // Ensure you have placed an audio file at sampleAudioPath
                    // and that the app has permission to read it.
                    Log.d("AudioPlayerControls", "Attempting to play: $sampleAudioPath")
                    val playIntent = Intent(context, AudioService::class.java).apply {
                        action = AudioService.ACTION_PLAY
                        putExtra(AudioService.EXTRA_AUDIO_FILE, sampleAudioPath)
                    }
                    context.startService(playIntent)
                }
                // Optimistically update UI, will be confirmed by LaunchedEffect
                 isPlayingState = !audioService.isPlaying 
            }) {
                Text(if (isPlayingState) "Pause" else "Play")
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = "Status: ${if (isPlayingState) "Playing" else "Paused/Stopped"}")
            Text(text = "File: ${audioService.audioFile ?: "None"}") 
            Text(text = "Position: ${formatTime(currentPlaybackPosition)} / ${formatTime(totalDuration)}")

        } else if (!hasAudioPermission) {
            Text("Please grant audio permission to use the player.")
        } else {
            Text("Waiting for service to connect or for permissions...")
        }
    }
}

fun formatTime(ms: Int): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

@Preview(showBackground = true)
@Composable
fun DefaultPreview() {
    Test2Theme {
        AudioPlayerControls(
            audioService = null,
            isServiceBound = false,
            hasAudioPermission = true,
            onRequestPermission = {}
        )
    }
}
