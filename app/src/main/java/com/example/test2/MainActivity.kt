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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.test2.ui.theme.Test2Theme
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures

class MainActivity : ComponentActivity() {
    private var audioService: AudioService? = null
    private var isServiceBound by mutableStateOf(false)
    var hasAudioPermission by mutableStateOf(false)
        private set

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as AudioService.AudioBinder
            audioService = binder.getService()
            isServiceBound = true
            Log.d("MainActivity", "AudioService connected")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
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
                MainScreen(
                    audioService = audioService,
                    isServiceBound = isServiceBound,
                    hasAudioPermission = hasAudioPermission,
                    onRequestPermission = { checkAndRequestAudioPermission() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Log.d("MainActivity", "onStart called - isServiceBound: $isServiceBound")
        if (!isServiceBound) {
            Intent(this, AudioService::class.java).also { intent ->
                bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }
            Log.d("MainActivity", "Attempting to bind AudioService")
        } else {
            Log.d("MainActivity", "Service already bound, skipping bind")
        }
    }

    override fun onStop() {
        super.onStop()
        // Don't unbind the service in onStop - only unbind in onDestroy
        // This prevents the service from being destroyed when opening file picker
        Log.d("MainActivity", "onStop called - keeping service bound")
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("MainActivity", "onDestroy called - isServiceBound: $isServiceBound")
        if (isServiceBound) {
            unbindService(connection)
            isServiceBound = false
            Log.d("MainActivity", "AudioService unbound in onDestroy")
        }
    }
}

private fun formatTime(millis: Int): String {
    val totalSeconds = millis / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

data class BottomNavItem(
    val route: String,
    val title: String,
    val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    audioService: AudioService?,
    isServiceBound: Boolean,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit
) {
    val navController = rememberNavController()

    val bottomNavItems = listOf(
        BottomNavItem(
            route = "library",
            title = "Library",
            icon = Icons.Default.Home
        ),
        BottomNavItem(
            route = "player",
            title = "Player",
            icon = Icons.Default.PlayArrow
        )
    )

    Scaffold(
        containerColor = Color.White,
        bottomBar = {
            NavigationBar(
                containerColor = Color.White,
                tonalElevation = 8.dp,
                modifier = Modifier.height(65.dp)
            ) {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination

                bottomNavItems.forEach { item ->
                    val isSelected = when (item.route) {
                        "library" -> currentDestination?.route == "library"
                        "player" -> currentDestination?.route?.startsWith("player") == true
                        else -> false
                    }

                    NavigationBarItem(
                        icon = {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title
                            )
                        },
                        label = { Text(item.title) },
                        selected = isSelected,
                        onClick = {
                            Log.d("MainScreen", "Bottom nav clicked: ${item.route}")
                            try {
                                when (item.route) {
                                    "library" -> {
                                        navController.navigate("library") {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                    "player" -> {
                                        navController.navigate("player/null") {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                }
                                Log.d("MainScreen", "Navigation completed for: ${item.route}")
                            } catch (e: Exception) {
                                Log.e("MainScreen", "Navigation error for ${item.route}", e)
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.Black,
                            selectedTextColor = Color.Black,
                            unselectedIconColor = Color.Gray,
                            unselectedTextColor = Color.Gray,
                            indicatorColor = Color(0xFFE8F5E9)
                        )
                    )
                }
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            NavigationGraph(
                navController = navController,
                audioService = audioService,
                isServiceBound = isServiceBound,
                hasAudioPermission = hasAudioPermission,
                onRequestPermission = onRequestPermission
            )
        }
    }
}

@Composable
fun AudiobookPlayer(
    modifier: Modifier = Modifier,
    audioService: AudioService?,
    isServiceBound: Boolean,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit,
    initialAudioUri: Uri? = null
) {
    val context = LocalContext.current

    var currentPlaybackPosition by remember { mutableStateOf(0) }
    var totalDuration by remember { mutableStateOf(0) }
    var isPlayingState by remember { mutableStateOf(audioService?.isPlaying ?: false) }
    var audioFileName by remember { mutableStateOf("Select Audio File") }
    var hasInitialized by remember { mutableStateOf(false) }

    // Initialize audio playback only once when URI is provided
    LaunchedEffect(initialAudioUri, isServiceBound, audioService) {
        Log.d("AudiobookPlayer", "LaunchedEffect triggered - URI: $initialAudioUri, isServiceBound: $isServiceBound, hasInitialized: $hasInitialized, audioService: ${audioService != null}")

        // Only initialize if we have a valid URI AND haven't initialized yet
        if (initialAudioUri != null && isServiceBound && !hasInitialized && audioService != null) {
            hasInitialized = true
            try {
                Log.d("AudiobookPlayer", "Starting service with URI in AudiobookPlayer")
                delay(100)
                val intent = Intent(context, AudioService::class.java).apply {
                    action = AudioService.ACTION_PLAY
                    putExtra(AudioService.EXTRA_AUDIO_FILE, initialAudioUri.toString())
                }
                context.startService(intent)
                Log.d("AudiobookPlayer", "Service started successfully")
            } catch (e: Exception) {
                Log.e("AudiobookPlayer", "Error starting service", e)
                hasInitialized = false
            }
        } else {
            Log.d("AudiobookPlayer", "Skipping service start - URI: ${initialAudioUri != null}, Bound: $isServiceBound, Init: $hasInitialized, Service: ${audioService != null}")
        }
    }

    // Update UI state periodically
    LaunchedEffect(isServiceBound, audioService) {
        if (!isServiceBound || audioService == null) return@LaunchedEffect
        try {
            while (true) {
                isPlayingState = audioService.isPlaying
                audioService.getCurrentFileName()?.let { fileName ->
                    audioFileName = fileName
                }
                currentPlaybackPosition = audioService.currentPosition
                totalDuration = audioService.duration
                delay(300)
            }
        } catch (e: Exception) {
            Log.e("AudiobookPlayer", "Error updating UI state", e)
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!hasAudioPermission) {
                PermissionCard(onRequestPermission = onRequestPermission)
                return@Column
            }

            if (isServiceBound && audioService != null) {
                PlayerContent(
                    audioFileName = audioFileName,
                    isPlayingState = isPlayingState,
                    currentPlaybackPosition = currentPlaybackPosition,
                    totalDuration = totalDuration,
                    onPlayPause = {
                        if (audioService.isPlaying) {
                            audioService.pauseAudio()
                        } else {
                            audioService.resumeAudio()
                        }
                    },
                    onSeek = { audioService.seekTo(it) },
                    onSkipForward = {
                        val newPosition = (audioService.currentPosition + 10000).coerceAtMost(audioService.duration)
                        audioService.seekTo(newPosition)
                    },
                    onSkipBackward = {
                        val newPosition = (audioService.currentPosition - 10000).coerceAtLeast(0)
                        audioService.seekTo(newPosition)
                    }
                )
            } else {
                LoadingIndicator()
            }
        }
    }
}

@Composable
fun PlayerContent(
    audioFileName: String,
    isPlayingState: Boolean,
    currentPlaybackPosition: Int,
    totalDuration: Int,
    onPlayPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSkipForward: () -> Unit,
    onSkipBackward: () -> Unit
) {
    Card(
        modifier = Modifier
            .size(220.dp, 280.dp)
            .shadow(12.dp, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8742F))
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = audioFileName.uppercase().replace("_", " ").take(20),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    lineHeight = 28.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier.size(90.dp).background(Color.White.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(45.dp),
                        tint = Color.White
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(20.dp))

    Text(
        text = audioFileName.replace("_", " ").split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } },
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        color = Color.Black,
        textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(4.dp))

    Text(
        text = "akrem bachta",
        fontSize = 13.sp,
        color = Color.Gray,
        textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(20.dp))

    // Animated Waveform with progress tracking
    val progress = if (totalDuration > 0) currentPlaybackPosition.toFloat() / totalDuration.toFloat() else 0f
    AnimatedWaveform(
        isPlaying = isPlayingState,
        progress = progress,
        onSeek = { seekProgress ->
            val seekPosition = (seekProgress * totalDuration).toInt()
            onSeek(seekPosition)
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
    )

    Spacer(modifier = Modifier.height(12.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = formatTime(currentPlaybackPosition), fontSize = 12.sp, color = Color.Gray)
        Text(text = formatTime(totalDuration), fontSize = 12.sp, color = Color.Gray)
    }

    Spacer(modifier = Modifier.height(20.dp))

    // Playback controls with skip buttons
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onSkipBackward, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.Replay10,
                contentDescription = "Skip back 10 seconds",
                modifier = Modifier.size(32.dp),
                tint = Color.Black
            )
        }

        IconButton(onClick = onPlayPause, modifier = Modifier.size(64.dp)) {
            Icon(
                imageVector = if (isPlayingState) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlayingState) "Pause" else "Play",
                modifier = Modifier.fillMaxSize(),
                tint = Color.Black
            )
        }

        IconButton(onClick = onSkipForward, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.Forward10,
                contentDescription = "Skip forward 10 seconds",
                modifier = Modifier.size(32.dp),
                tint = Color.Black
            )
        }
    }
}

@Composable
fun AnimatedWaveform(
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
                (sin(index * 0.3f) * 0.3f + 0.5f) * size.height * 0.6f
            }

            val x = index * barWidth + barWidth / 2
            val isInProgress = x <= progressWidth

            val barColor = when {
                isInProgress && isDragging -> Color(0xFF2E7D32)
                isInProgress -> Color(0xFF4CAF50)
                else -> Color(0xFFE0E0E0)
            }

            drawLine(
                color = barColor,
                start = Offset(x, size.height / 2f - barHeight / 2f),
                end = Offset(x, size.height / 2f + barHeight / 2f),
                strokeWidth = barWidth * 0.6f,
                cap = StrokeCap.Round
            )
        }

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

@Composable
fun PermissionCard(onRequestPermission: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Permission Required", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text("This app needs permission to access your audio files to play them.", textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRequestPermission) {
                Text("Grant Permission")
            }
        }
    }
}

@Composable
fun LoadingIndicator() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}