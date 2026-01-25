// Navigation.kt
package com.example.test2

import android.content.Intent
import android.net.Uri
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
    onDeleteAudioBook: (AudioBook) -> Unit,
    currentAudiobookUri: Uri?,
    onCurrentAudiobookChange: (Uri?) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            Log.d("NavigationGraph", "Destination changed to: ${destination.route}")
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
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
                    audioBook.audioUri?.let { uri ->
                        onCurrentAudiobookChange(uri)

                        coroutineScope.launch {
                            try {
                                val playIntent = Intent(context, AudioService::class.java).apply {
                                    action = AudioService.ACTION_PLAY
                                    putExtra(AudioService.EXTRA_AUDIO_FILE, uri.toString())
                                }
                                context.startService(playIntent)
                                delay(200)
                                navController.navigate("player/null") { launchSingleTop = true }
                            } catch (e: Exception) {
                                Log.e("NavigationGraph", "Error starting playback", e)
                            }
                        }
                    }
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
        ) {
            AudiobookPlayer(
                audioService = audioService,
                isServiceBound = isServiceBound,
                hasAudioPermission = hasAudioPermission,
                onRequestPermission = onRequestPermission,
                currentAudioUri = currentAudiobookUri
            )
        }
    }
}
