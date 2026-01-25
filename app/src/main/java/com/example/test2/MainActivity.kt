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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.test2.ui.theme.Test2Theme
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

// ========= Audible vibes palette (LIGHT + ORANGE) =========
private val AudibleBg = Color(0xFFF7F3EE)        // warm paper
private val AudibleCard = Color(0xFFFFFFFF)      // white
private val AudibleCard2 = Color(0xFFFFFFFF)     // white
private val AudibleOrange = Color(0xFFF8991D)    // audible-like orange
private val AudibleOrangeSoft = Color(0xFFFFF1DC)
private val AudibleText = Color(0xFF141414)
private val AudibleMuted = Color(0xFF6B6B6B)
private val AudibleLine = Color(0xFFE8E1D9)
private val AudibleError = Color(0xFFD32F2F)

sealed class TranscriptionState {
    object Idle : TranscriptionState()
    object Loading : TranscriptionState()
    data class Success(val transcript: String) : TranscriptionState()
    data class Error(val message: String) : TranscriptionState()
}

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
            hasAudioPermission = isGranted
            if (isGranted) Log.d("MainActivity", "Audio permission granted")
            else Log.e("MainActivity", "Audio permission denied")
        }

    private fun checkAndRequestAudioPermission() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        when {
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED -> {
                hasAudioPermission = true
            }
            shouldShowRequestPermissionRationale(permission) -> {
                requestPermissionLauncher.launch(permission)
            }
            else -> {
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
        if (!isServiceBound) {
            Intent(this, AudioService::class.java).also { intent ->
                bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isServiceBound) {
            unbindService(connection)
            isServiceBound = false
        }
    }
}

private fun formatTime(millis: Int): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d:%02d", hours, minutes, seconds)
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
    var audioBooks by remember { mutableStateOf<List<AudioBook>>(emptyList()) }
    var currentAudiobookUri by remember { mutableStateOf<Uri?>(null) }

    val bottomNavItems = listOf(
        BottomNavItem(route = "library", title = "Library", icon = Icons.Default.Home),
        BottomNavItem(route = "player", title = "Player", icon = Icons.Default.PlayArrow)
    )

    Scaffold(
        containerColor = AudibleBg,
        bottomBar = {
            NavigationBar(
                containerColor = AudibleCard,
                tonalElevation = 10.dp,
                modifier = Modifier.height(68.dp)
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
                        icon = { Icon(item.icon, contentDescription = item.title) },
                        label = { Text(item.title) },
                        selected = isSelected,
                        onClick = {
                            if (isSelected) return@NavigationBarItem
                            when (item.route) {
                                "library" -> navController.navigate("library") { launchSingleTop = true }
                                "player" -> navController.navigate("player/null") { launchSingleTop = true }
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AudibleOrange,
                            selectedTextColor = AudibleOrange,
                            unselectedIconColor = AudibleMuted,
                            unselectedTextColor = AudibleMuted,
                            indicatorColor = AudibleOrangeSoft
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
                onRequestPermission = onRequestPermission,
                audioBooks = audioBooks,
                onAddAudioBook = { book -> audioBooks = audioBooks + book },
                onDeleteAudioBook = { book -> audioBooks = audioBooks.filter { it.id != book.id } },
                currentAudiobookUri = currentAudiobookUri,
                onCurrentAudiobookChange = { uri: Uri? -> currentAudiobookUri = uri }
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
    initialAudioUri: Uri? = null,
    currentAudioUri: Uri? = null
) {
    val context = LocalContext.current

    var currentPlaybackPosition by remember { mutableStateOf(0) }
    var totalDuration by remember { mutableStateOf(0) }
    var isPlayingState by remember { mutableStateOf(audioService?.isPlaying ?: false) }
    var audioFileName by remember { mutableStateOf("No Audio Playing") }

    // Transcription UI state
    var transcriptionState by remember { mutableStateOf<TranscriptionState>(TranscriptionState.Idle) }
    var partialTranscript by remember { mutableStateOf("") }

    // Force retry even if URI doesn't change
    var transcribeNonce by remember { mutableStateOf(0) }
    var lastTranscribedKey by remember { mutableStateOf<String?>(null) }

    // Update player UI
    LaunchedEffect(isServiceBound, audioService) {
        if (!isServiceBound || audioService == null) return@LaunchedEffect
        while (true) {
            isPlayingState = audioService.isPlaying
            audioService.getCurrentFileName()?.let { audioFileName = it }
            currentPlaybackPosition = audioService.currentPosition
            totalDuration = audioService.duration
            delay(300)
        }
    }

    // ✅ AUTO transcription (runs when current audio changes OR retry)
    LaunchedEffect(currentAudioUri, transcribeNonce) {
        val uri = currentAudioUri ?: return@LaunchedEffect
        val key = uri.toString()

        val alreadyDone = (lastTranscribedKey == key) && (transcriptionState is TranscriptionState.Success)
        if (alreadyDone) return@LaunchedEffect

        lastTranscribedKey = key
        partialTranscript = ""
        transcriptionState = TranscriptionState.Loading

        val result = VoskTranscriber.transcribeAudio(
            context = context,
            audioUri = uri,
            onPartial = { partial ->
                partialTranscript = partial
            }
        )

        transcriptionState = when (result) {
            is TranscriptionResult.Success -> TranscriptionState.Success(result.transcript)
            is TranscriptionResult.Error -> TranscriptionState.Error(result.message)
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = AudibleBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp),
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
                        if (audioService.isPlaying) audioService.pauseAudio()
                        else audioService.resumeAudio()
                    },
                    onSeek = { audioService.seekTo(it) },
                    onSkipForward = {
                        val newPosition = (audioService.currentPosition + 10000).coerceAtMost(audioService.duration)
                        audioService.seekTo(newPosition)
                    },
                    onSkipBackward = {
                        val newPosition = (audioService.currentPosition - 10000).coerceAtLeast(0)
                        audioService.seekTo(newPosition)
                    },
                    transcriptionState = transcriptionState,
                    partialTranscript = partialTranscript,
                    onRetry = { transcribeNonce++ }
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
    onSkipBackward: () -> Unit,
    transcriptionState: TranscriptionState,
    partialTranscript: String,
    onRetry: () -> Unit
) {
    // Cover card (Audible light)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .shadow(10.dp, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = AudibleCard2)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(AudibleOrangeSoft, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = AudibleOrange,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = audioFileName.replace("_", " ").take(38),
                        color = AudibleText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 2
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Now playing",
                        color = AudibleMuted,
                        fontSize = 12.sp
                    )
                }
            }

            // Waveform seek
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
                    .height(70.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = formatTime(currentPlaybackPosition), fontSize = 12.sp, color = AudibleMuted)
                Text(text = formatTime(totalDuration), fontSize = 12.sp, color = AudibleMuted)
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Controls
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onSkipBackward, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Default.Replay10, contentDescription = "Back 10s", tint = AudibleText, modifier = Modifier.size(30.dp))
        }
        IconButton(onClick = onPlayPause, modifier = Modifier.size(72.dp)) {
            Icon(
                imageVector = if (isPlayingState) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                contentDescription = "Play/Pause",
                tint = AudibleOrange,
                modifier = Modifier.fillMaxSize()
            )
        }
        IconButton(onClick = onSkipForward, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = AudibleText, modifier = Modifier.size(30.dp))
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Transcript UI (auto + scroll)
    TranscriptPanel(
        transcriptionState = transcriptionState,
        partialTranscript = partialTranscript,
        onRetry = onRetry
    )
}

@Composable
fun TranscriptPanel(
    transcriptionState: TranscriptionState,
    partialTranscript: String,
    onRetry: () -> Unit
) {
    val scroll = rememberScrollState()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AudibleCard)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ClosedCaption, contentDescription = null, tint = AudibleOrange)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Transcript",
                    color = AudibleText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )

                IconButton(onClick = onRetry) {
                    Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = AudibleMuted)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // ✅ Always scroll container (Loading + Success + Error)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 240.dp)
                    .background(Color.Transparent)
                    .verticalScroll(scroll)
            ) {
                when (transcriptionState) {
                    is TranscriptionState.Idle -> {
                        Text(
                            text = "Waiting for audio…",
                            color = AudibleMuted,
                            fontSize = 13.sp
                        )
                    }

                    is TranscriptionState.Loading -> {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = AudibleOrange,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Auto-transcribing…",
                                    color = AudibleMuted,
                                    fontSize = 13.sp
                                )
                            }

                            // ✅ partial transcript scrolls too
                            if (partialTranscript.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = partialTranscript,
                                    color = AudibleText,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
                                )
                            } else {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Listening…",
                                    color = AudibleMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    is TranscriptionState.Success -> {
                        Text(
                            text = transcriptionState.transcript,
                            color = AudibleText,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }

                    is TranscriptionState.Error -> {
                        Text(
                            text = "Error: ${transcriptionState.message}",
                            color = AudibleError,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // subtle divider
            Divider(color = AudibleLine)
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

    LaunchedEffect(progress) {
        if (!isDragging) dragProgress = progress
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            animatedValues.forEach { it.value = Random.nextFloat() }
            delay(200)
        }
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val tapProgress = (offset.x / size.width).coerceIn(0f, 1f)
                    onSeek(tapProgress)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragProgress = (offset.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isDragging = false
                        onSeek(dragProgress)
                    }
                ) { change, _ ->
                    dragProgress = (change.position.x / size.width).coerceIn(0f, 1f)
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
            val inProgress = x <= progressWidth

            val barColor = when {
                inProgress -> AudibleOrange
                else -> AudibleLine
            }

            drawLine(
                color = barColor,
                start = Offset(x, size.height / 2f - barHeight / 2f),
                end = Offset(x, size.height / 2f + barHeight / 2f),
                strokeWidth = barWidth * 0.6f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun PermissionCard(onRequestPermission: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = AudibleCard)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Permission Required", color = AudibleText, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "This app needs permission to access your audio files.",
                textAlign = TextAlign.Center,
                color = AudibleMuted
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(containerColor = AudibleOrange, contentColor = Color.Black)
            ) {
                Text("Grant Permission", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun LoadingIndicator() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = AudibleOrange)
    }
}
