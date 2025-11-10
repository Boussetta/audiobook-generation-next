package com.example.test2

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.util.Log

sealed class Screen(val route: String) {
    object Player : Screen("player/{audioUri}") {
        fun createRoute(audioUri: String) = "player/$audioUri"
    }
    object Library : Screen("library")
}

@Composable
fun NavigationGraph(
    navController: NavHostController,
    audioService: AudioService?,
    isServiceBound: Boolean,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    NavHost(
        navController = navController,
        startDestination = Screen.Library.route
    ) {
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
            val audioUriString = backStackEntry.arguments?.getString("audioUri")
            val audioUri = if (audioUriString != null && audioUriString != "null") {
                Uri.parse(Uri.decode(audioUriString))
            } else {
                null
            }

            // Don't pass initialAudioUri - service already started
            AudiobookPlayer(
                audioService = audioService,
                isServiceBound = isServiceBound,
                hasAudioPermission = hasAudioPermission,
                onRequestPermission = onRequestPermission,
                initialAudioUri = null
            )
        }

        composable(Screen.Library.route) {
            LibraryScreen(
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

                                // Wait a bit for service to initialize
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
    }
}