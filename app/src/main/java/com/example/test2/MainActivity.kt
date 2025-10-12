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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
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
    var audioFileName by remember { mutableStateOf("Select Audio File") }
    var selectedAudioUri by remember { mutableStateOf<Uri?>(null) }

    // Audio file picker launcher
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            selectedAudioUri = it
            // Extract filename from URI
            val cursor = context.contentResolver.query(it, null, null, null, null)
            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val displayNameIndex = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (displayNameIndex != -1) {
                        audioFileName = c.getString(displayNameIndex) ?: "Selected Audio"
                    }
                }
            }
            Log.d("AudioPicker", "Selected audio file: $audioFileName")
        }
    }

    // Get audio file name from service
    LaunchedEffect(audioService) {
        audioService?.let { service ->
            if (audioFileName == "Select Audio File" || audioFileName == "Audio File") {
                audioFileName = "michael" // Default file name
            }
        }
    }

    LaunchedEffect(audioService?.isPlaying) {
        isPlayingState = audioService?.isPlaying ?: false
    }

    // Optimized position update
    LaunchedEffect(isServiceBound, isPlayingState) {
        while (isServiceBound && isPlayingState && audioService != null) {
            currentPlaybackPosition = audioService.currentPosition
            totalDuration = audioService.duration
            delay(500)
        }
        if(isServiceBound && audioService != null && !isPlayingState) {
            currentPlaybackPosition = audioService.currentPosition
            totalDuration = audioService.duration
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 24.dp)
    ) {
        // Main Content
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

            if (hasAudioPermission) {
                // File picker button
                Button(
                    onClick = {
                        audioPickerLauncher.launch("audio/*")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFF9800)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Select Audio File", color = Color.White)
                }
            }

            if (isServiceBound && audioService != null && hasAudioPermission) {
                // Book Cover
                Card(
                    modifier = Modifier
                        .size(280.dp, 350.dp)
                        .shadow(12.dp, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFE8742F)
                    )
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            // Display audio file name instead of "COMEDY LESSONS"
                            Text(
                                text = audioFileName.uppercase().replace("_", " ").take(20),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                lineHeight = 36.sp
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            // Person illustration placeholder
                            Box(
                                modifier = Modifier
                                    .size(120.dp)
                                    .background(
                                        Color.White.copy(alpha = 0.2f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(60.dp),
                                    tint = Color.White
                                )
                            }
                        }
                    }
                    
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Episode Title
                Text(
                    text = audioFileName.replace("_", " ").split(" ")
                        .joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "akrem bachta",
                    fontSize = 14.sp,
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(32.dp))

                // Interactive Audio Waveform
                InteractiveAudioWaveform(
                    isPlaying = isPlayingState,
                    progress = if (totalDuration > 0) currentPlaybackPosition.toFloat() / totalDuration.toFloat() else 0f,
                    onSeek = { progress ->
                        val seekPosition = (progress * totalDuration).toInt()
                        audioService.seekTo(seekPosition)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Time Progress
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(currentPlaybackPosition),
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Text(
                        text = formatTime(totalDuration),
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Control Buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Skip backward 10s
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        IconButton(
                            onClick = {
                                val newPosition = (currentPlaybackPosition - 10000).coerceAtLeast(0)
                                audioService.seekTo(newPosition)
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Skip back 10 seconds",
                                tint = Color.Black,
                                modifier = Modifier
                                    .size(28.dp)
                                    .graphicsLayer(scaleX = -1f)
                            )
                        }
                        Text(
                            text = "10s",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Play/Pause Button
                    FloatingActionButton(
                        onClick = {
                            if (audioService.isPlaying) {
                                audioService.pauseAudio()
                            } else {
                                // Check if audio is already prepared, if so just resume
                                if (audioService.duration > 0) {
                                    // Audio is already loaded, just resume
                                    audioService.resumeAudio()
                                } else {
                                    // Use selected file or default
                                    val audioUri = selectedAudioUri ?: Uri.parse("android.resource://${context.packageName}/${R.raw.micheal}")
                                    Log.d("AudioPlayerControls", "Attempting to play URI: $audioUri")
                                    val playIntent = Intent(context, AudioService::class.java).apply {
                                        action = AudioService.ACTION_PLAY
                                        putExtra(AudioService.EXTRA_AUDIO_FILE, audioUri.toString())
                                    }
                                    context.startService(playIntent)
                                }
                            }
                            isPlayingState = !audioService.isPlaying
                        },
                        modifier = Modifier.size(72.dp),
                        containerColor = Color.Black,
                        contentColor = Color.White
                    ) {
                        Icon(
                            imageVector = if (isPlayingState) Icons.Filled.Clear else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlayingState) "Pause" else "Play",
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Fast forward 10s
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        IconButton(
                            onClick = {
                                val newPosition = (currentPlaybackPosition + 10000).coerceAtMost(totalDuration)
                                audioService.seekTo(newPosition)
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Skip forward 10 seconds",
                                tint = Color.Black,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "10s",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // About section
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "About this episode",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Black,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFF8F9FA)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "Episode Description",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.Black,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            Text(
                                text = "Join us for an engaging discussion about comedy, storytelling, and the art of making people laugh. In this episode, we explore different comedic techniques, timing, and how humor can be used as a powerful tool for connection and communication.",
                                fontSize = 13.sp,
                                color = Color(0xFF666666),
                                lineHeight = 18.sp
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Duration",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.Gray
                                    )
                                    Text(
                                        text = formatTime(totalDuration),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.Black
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Text(
                                        text = "Release Date",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.Gray
                                    )
                                    Text(
                                        text = "Sept 19, 2025",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.Black
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (!hasAudioPermission) {
                // Permission UI already shown above
            } else {
                // Loading state
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = Color.Black
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Loading...",
                            color = Color.Gray
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InteractiveAudioWaveform(
    isPlaying: Boolean,
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedValues = remember { List(50) { mutableStateOf(Random.nextFloat()) } }
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableStateOf(progress) }

    // Update drag progress when not dragging
    LaunchedEffect(progress) {
        if (!isDragging) {
            dragProgress = progress
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            animatedValues.forEach { value ->
                value.value = Random.nextFloat()
            }
            delay(200)
        }
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        val tapProgress = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeek(tapProgress)
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val newProgress = (offset.x / size.width).coerceIn(0f, 1f)
                        dragProgress = newProgress
                    },
                    onDragEnd = {
                        isDragging = false
                        onSeek(dragProgress)
                    }
                ) { change, _ ->
                    val newProgress = (change.position.x / size.width).coerceIn(0f, 1f)
                    dragProgress = newProgress
                }
            }
    ) {
        val barWidth = size.width / animatedValues.size
        val currentProgress = if (isDragging) dragProgress else progress
        val progressWidth = size.width * currentProgress

        animatedValues.forEachIndexed { index, animatedValue ->
            val barHeight = if (isPlaying) {
                (animatedValue.value * 0.7f + 0.3f) * size.height
            } else {
                // Ensure all literals are floats (e.g., 0.3f) and sin input is float
                (sin(index * 0.3f) * 0.3f + 0.5f) * size.height * 0.6f
            }

            val x = index * barWidth + barWidth / 2
            val isInProgress = x <= progressWidth

            // Enhanced visual feedback for interactive waveform
            val barColor = when {
                isInProgress && isDragging -> Color(0xFF2E7D32) // Darker green when dragging
                isInProgress -> Color(0xFF4CAF50) // Green for played portion
                else -> Color(0xFFE0E0E0) // Gray for unplayed portion
            }

            drawLine(
                color = barColor,
                start = Offset(x, size.height / 2f - barHeight / 2f),
                end = Offset(x, size.height / 2f + barHeight / 2f),
                strokeWidth = barWidth * 0.6f,
                cap = StrokeCap.Round
            )
        }

        // Draw a subtle progress indicator line when dragging
        if (isDragging) {
            drawLine(
                color = Color(0xFF1976D2),
                start = Offset(progressWidth, 0f),
                end = Offset(progressWidth, size.height),
                strokeWidth = 3.dp.toPx(),
                alpha = 0.8f
            )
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
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.White
        ) {
            AudiobookPlayer(
                audioService = null,
                isServiceBound = false,
                hasAudioPermission = true,
                onRequestPermission = {}
            )
        }
    }
}
