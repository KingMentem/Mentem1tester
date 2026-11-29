package com.example

import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.JoinRoomScreen
import com.example.ui.screens.PlayerBuzzerScreen
import com.example.ui.screens.PracticeBuzzerScreen
import com.example.ui.screens.RefereeScreen
import com.example.ui.theme.QuizBuzzerTheme
import com.example.viewmodel.QuizViewModel

object AppRoutes {
    const val HOME = "home"
    const val JOIN_ROOM = "join_room"
    const val PLAYER_BUZZER = "player_buzzer"
    const val REFEREE = "referee"
    const val PRACTICE = "practice"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        setContent {
            QuizBuzzerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val navController = rememberNavController()
                    val quizViewModel: QuizViewModel = viewModel()

                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.HOME
                    ) {
                        composable(AppRoutes.HOME) {
                            HomeScreen(
                                onStartRefereeRoom = { roomName, redName, blueName, answerSec, cooldownSec, targetScore ->
                                    quizViewModel.startRefereeRoom(
                                        roomName = roomName,
                                        redTeamName = redName,
                                        blueTeamName = blueName,
                                        answerSec = answerSec,
                                        cooldownSec = cooldownSec,
                                        targetThreshold = targetScore
                                    )
                                    navController.navigate(AppRoutes.REFEREE)
                                },
                                onNavigateJoinRoom = {
                                    navController.navigate(AppRoutes.JOIN_ROOM)
                                },
                                onNavigatePractice = {
                                    navController.navigate(AppRoutes.PRACTICE)
                                }
                            )
                        }
                        composable(AppRoutes.JOIN_ROOM) {
                            JoinRoomScreen(
                                viewModel = quizViewModel,
                                onBack = { navController.popBackStack() },
                                onJoinedRoom = {
                                    navController.navigate(AppRoutes.PLAYER_BUZZER) {
                                        popUpTo(AppRoutes.JOIN_ROOM) { inclusive = true }
                                    }
                                }
                            )
                        }
                        composable(AppRoutes.PLAYER_BUZZER) {
                            PlayerBuzzerScreen(
                                viewModel = quizViewModel,
                                onExitRoom = {
                                    navController.popBackStack(AppRoutes.HOME, inclusive = false)
                                }
                            )
                        }
                        composable(AppRoutes.REFEREE) {
                            RefereeScreen(
                                viewModel = quizViewModel,
                                onCloseRoom = {
                                    navController.popBackStack(AppRoutes.HOME, inclusive = false)
                                }
                            )
                        }
                        composable(AppRoutes.PRACTICE) {
                            PracticeBuzzerScreen(
                                viewModel = quizViewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
