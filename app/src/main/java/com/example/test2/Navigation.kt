package com.example.test2

import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed class Screen(val route: String) {
    object Library : Screen("library")
    object Player : Screen("player/{audioUri}")
}

@Composable
fun NavigationGraph(
    navController: NavHostController,
    audioService: AudioService?,
    isServiceBound: Boolean,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit,
    audioBooks: List<AudioBook>,
    onAddAudioBook: (AudioBook) -> Unit,
    onDeleteAudioBook: (AudioBook) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            Log.d("NavigationGraph", "Destination changed to: ${destination.route}")
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Library.route
    ) {
        composable(Screen.Library.route) {
            LibraryScreen(
                audioBooks = audioBooks,
                onAddAudioBook = onAddAudioBook,
                onDeleteAudioBook = onDeleteAudioBook,
                onAudioBookClick = { audioBook ->
                    Log.d("NavigationGraph", "Audiobook clicked: ${audioBook.title}")
                    audioBook.audioUri?.let { uri ->
                        Log.d("NavigationGraph", "Starting service with URI: $uri")

                        coroutineScope.launch {
                            try {
                                // Start the service
                                val playIntent = Intent(context, AudioService::class.java).apply {
                                    action = AudioService.ACTION_PLAY
                                    putExtra(AudioService.EXTRA_AUDIO_FILE, uri.toString())
                                }
                                context.startService(playIntent)
                                Log.d("NavigationGraph", "Service started successfully")

                                // Small delay to ensure service processes the intent
                                delay(200)

                                // Navigate to player
                                Log.d("NavigationGraph", "Navigating to player")
                                navController.navigate("player/null") {
                                    launchSingleTop = true
                                }
                                Log.d("NavigationGraph", "Navigation completed")

                            } catch (e: Exception) {
                                Log.e("NavigationGraph", "Error in audiobook click handler", e)
                            }
                        }
                    } ?: Log.e("NavigationGraph", "Audio URI is null!")
                }
            )
        }

        composable(
            route = "player/{audioUri}",
            arguments = listOf(
                navArgument("audioUri") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            // The audio is already playing via service, just show the player UI
            AudiobookPlayer(
                audioService = audioService,
                isServiceBound = isServiceBound,
                hasAudioPermission = hasAudioPermission,
                onRequestPermission = onRequestPermission,
                initialAudioUri = null // Don't restart playback
            )
        }
    }
}