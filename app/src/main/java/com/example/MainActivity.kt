package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.AuthSessionGateway
import com.example.data.CloudMatchRepository
import com.example.data.CloudMatchStore
import com.example.data.CloudSessionController
import com.example.data.FirebaseAuthSessionGateway
import com.example.data.SignedInAccount
import com.example.model.BuzzerSoundStyle
import com.example.model.GameMode
import com.example.model.MatchHistoryRecord
import com.example.model.MatchPhase
import com.example.model.RoomConnectionMode
import com.example.model.TeamSide
import com.example.network.ConnectionStatus
import com.example.ui.components.LocalNoAnimations
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.JoinRoomScreen
import com.example.ui.screens.PlayerBuzzerScreen
import com.example.ui.screens.PracticeBuzzerScreen
import com.example.ui.screens.RefereeScreen
import com.example.ui.theme.QuizBuzzerTheme
import com.example.viewmodel.CloudMatchViewModel
import com.example.viewmodel.CloudUiState
import com.example.viewmodel.QuizViewModel
import com.example.viewmodel.RelayHealthState
import kotlinx.coroutines.launch

object AppRoutes {
    const val HOME = "home"
    const val JOIN_ROOM = "join_room"
    const val PLAYER_BUZZER = "player_buzzer"
    const val REFEREE = "referee"
    const val PRACTICE = "practice"
}

private data class PendingRoomConfig(
    val roomName: String,
    val mode: GameMode,
    val teamCount: Int,
    val teamNames: Map<TeamSide, String>,
    val answerSec: Int,
    val cooldownSec: Int,
    val targetScore: Int,
    val connectionMode: RoomConnectionMode,
    val relayUrl: String
)

private data class CloudSyncUiSnapshot(
    val mergedHistory: List<MatchHistoryRecord>,
    val isSyncing: Boolean,
    val error: String?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Global Anti-AFK: never dim or lock screen while the quiz app is open
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        setContent {
            QuizBuzzerTheme {
                MentemAppContent()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
fun MentemAppContent(
    quizViewModel: QuizViewModel = viewModel(),
    authGateway: AuthSessionGateway = remember { FirebaseAuthSessionGateway() },
    cloudStoreFactory: ((SignedInAccount) -> CloudMatchStore)? = null,
    onCloudViewModelLifecycleChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.HOME
    val isOnHomeScreen = currentRoute == AppRoutes.HOME

    val noAnimations by quizViewModel.noAnimations.collectAsStateWithLifecycle()
    val matchHistory by quizViewModel.matchHistory.collectAsStateWithLifecycle()
    val savedRunningMatch by quizViewModel.savedRunningMatch.collectAsStateWithLifecycle()
    val relayHealthState by quizViewModel.relayHealthState.collectAsStateWithLifecycle()
    val selectedSoundStyle by quizViewModel.selectedSoundStyle.collectAsStateWithLifecycle()
    val isHostRunning by quizViewModel.isHostRunning.collectAsStateWithLifecycle()
    val clientStatus by quizViewModel.clientStatus.collectAsStateWithLifecycle()
    val hostGameState by quizViewModel.hostGameState.collectAsStateWithLifecycle()
    val clientGameState by quizViewModel.clientGameState.collectAsStateWithLifecycle()

    val isLiveQuestion = !isOnHomeScreen ||
        (isHostRunning && hostGameState.matchPhase == MatchPhase.IN_MATCH) ||
        (clientStatus == ConnectionStatus.CONNECTED && clientGameState.matchPhase == MatchPhase.IN_MATCH)

    val sessionController = remember(authGateway) { CloudSessionController(authGateway) }
    val signedInAccount by sessionController.signedInAccount.collectAsStateWithLifecycle()
    val isSigningIn by sessionController.isSigningIn.collectAsStateWithLifecycle()
    val signInNotice by sessionController.signInNotice.collectAsStateWithLifecycle()

    // Lazy background restore: runs ONLY on Home, NEVER at initial cold start frame or during a live question.
    LaunchedEffect(sessionController, isOnHomeScreen, isLiveQuestion) {
        sessionController.restoreIfEligibleOnHome(
            context = context,
            isOnHomeScreen = isOnHomeScreen,
            isLiveQuestion = isLiveQuestion
        )
    }

    // Track pending deletions made outside Home so cloud delete is deferred until Home (never during a match).
    val pendingCloudDeletes = remember { LinkedHashSet<String>() }
    var pendingCloudClearAll by remember { mutableStateOf(false) }

    LaunchedEffect(quizViewModel) {
        launch {
            quizViewModel.deletedMatchIdEvents.collect { deletedId ->
                if (signedInAccount != null) {
                    pendingCloudDeletes.add(deletedId)
                }
            }
        }
        launch {
            quizViewModel.clearedHistoryEvents.collect {
                if (signedInAccount != null) {
                    pendingCloudClearAll = true
                    pendingCloudDeletes.clear()
                }
            }
        }
    }

    // CloudMatchViewModel only exists when a user is signed in.
    val activeAccount = signedInAccount
    val cloudMatchViewModel: CloudMatchViewModel? = if (activeAccount != null) {
        val scopedStoreOwner = remember(activeAccount.uid) {
            object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
        }
        DisposableEffect(scopedStoreOwner) {
            onCloudViewModelLifecycleChange(true)
            onDispose {
                scopedStoreOwner.viewModelStore.clear()
                onCloudViewModelLifecycleChange(false)
            }
        }
        viewModel(
            viewModelStoreOwner = scopedStoreOwner,
            key = "cloud_${activeAccount.uid}",
            factory = viewModelFactory {
                initializer {
                    val store = cloudStoreFactory?.invoke(activeAccount)
                        ?: CloudMatchRepository(context.applicationContext)
                    CloudMatchViewModel(
                        repository = store,
                        currentUserId = activeAccount.uid
                    )
                }
            }
        )
    } else {
        null
    }

    val cloudSyncSnapshot = if (cloudMatchViewModel != null && activeAccount != null && isOnHomeScreen && !isLiveQuestion) {
        ActiveCloudSyncBridge(
            account = activeAccount,
            quizViewModel = quizViewModel,
            cloudMatchViewModel = cloudMatchViewModel,
            localMatchHistory = matchHistory,
            selectedSoundStyle = selectedSoundStyle,
            pendingCloudDeletes = pendingCloudDeletes,
            pendingCloudClearAll = pendingCloudClearAll,
            onFlushedDeletes = { pendingCloudDeletes.clear() },
            onFlushedClearAll = { pendingCloudClearAll = false }
        )
    } else {
        CloudSyncUiSnapshot(
            mergedHistory = matchHistory,
            isSyncing = false,
            error = null
        )
    }

    var pendingRoom by remember { mutableStateOf<PendingRoomConfig?>(null) }
    var pendingRestore by remember { mutableStateOf(false) }

    fun launchRefereeRoom(cfg: PendingRoomConfig) {
        quizViewModel.startRefereeRoom(
            roomName = cfg.roomName,
            mode = cfg.mode,
            teamCount = cfg.teamCount,
            teamNames = cfg.teamNames,
            answerSec = cfg.answerSec,
            cooldownSec = cfg.cooldownSec,
            targetThreshold = cfg.targetScore,
            connectionMode = cfg.connectionMode,
            relayUrl = cfg.relayUrl
        )
        navController.navigate(AppRoutes.REFEREE)
    }

    fun launchRestoredRefereeRoom() {
        if (quizViewModel.restoreSavedRefereeMatch()) {
            navController.navigate(AppRoutes.REFEREE)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        when {
            pendingRoom != null -> {
                val cfg = pendingRoom!!
                pendingRoom = null
                launchRefereeRoom(cfg)
            }
            pendingRestore -> {
                pendingRestore = false
                launchRestoredRefereeRoom()
            }
        }
    }

    fun needsNotificationPermissionPrompt(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                quizViewModel.reconnectClientIfNeeded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalNoAnimations provides noAnimations
    ) {
        NavHost(
            navController = navController,
            startDestination = AppRoutes.HOME,
            enterTransition = {
                if (noAnimations) EnterTransition.None else androidx.compose.animation.fadeIn()
            },
            exitTransition = {
                if (noAnimations) ExitTransition.None else androidx.compose.animation.fadeOut()
            },
            popEnterTransition = {
                if (noAnimations) EnterTransition.None else androidx.compose.animation.fadeIn()
            },
            popExitTransition = {
                if (noAnimations) ExitTransition.None else androidx.compose.animation.fadeOut()
            }
        ) {
            composable(AppRoutes.HOME) {
                HomeScreen(
                    initialRoomName = quizViewModel.savedRoomName,
                    initialGameMode = quizViewModel.savedGameMode,
                    initialTeamCount = quizViewModel.savedTeamCount,
                    initialTeamNames = quizViewModel.savedTeamNames,
                    initialAnswerSec = quizViewModel.savedAnswerSec,
                    initialCooldownSec = quizViewModel.savedCooldownSec,
                    initialTargetThreshold = quizViewModel.savedTargetThreshold,
                    initialConnectionMode = quizViewModel.savedConnectionMode,
                    initialRelayUrl = quizViewModel.savedRelayUrl,
                    relayHealthState = relayHealthState,
                    onPingRelayHealth = { url -> quizViewModel.checkRelayHealth(url) },
                    onSaveRelayUrl = { url -> quizViewModel.saveRelayUrl(url) },
                    onSaveConnectionMode = { mode -> quizViewModel.saveConnectionMode(mode) },
                    matchHistory = cloudSyncSnapshot.mergedHistory,
                    onDeleteMatchHistory = { quizViewModel.deleteMatchHistoryItem(it) },
                    onClearMatchHistory = { quizViewModel.clearMatchHistory() },
                    savedRunningMatch = savedRunningMatch,
                    onRestoreRunningMatch = {
                        if (needsNotificationPermissionPrompt()) {
                            pendingRoom = null
                            pendingRestore = true
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            launchRestoredRefereeRoom()
                        }
                    },
                    onDismissSavedMatch = { quizViewModel.dismissSavedRefereeMatch() },
                    signedInUserName = activeAccount?.displayName,
                    signedInUserEmail = activeAccount?.email,
                    isSigningIn = isSigningIn,
                    isCloudSyncing = cloudSyncSnapshot.isSyncing,
                    cloudStatusError = signInNotice ?: cloudSyncSnapshot.error,
                    onRequestCloudSignIn = {
                        coroutineScope.launch {
                            sessionController.startSignInOnDemand(context)
                        }
                    },
                    onDismissCloudError = {
                        sessionController.dismissSignInNotice()
                        cloudMatchViewModel?.dismissError()
                    },
                    onSignOut = if (activeAccount != null) {
                        {
                            coroutineScope.launch {
                                pendingCloudDeletes.clear()
                                pendingCloudClearAll = false
                                sessionController.signOut(context)
                            }
                        }
                    } else {
                        null
                    },
                    noAnimations = noAnimations,
                    onToggleNoAnimations = { quizViewModel.toggleNoAnimations() },
                    onStartRefereeRoom = { roomName, mode, teamCount, teamNames, answerSec, cooldownSec, targetScore, connMode, relayUrl ->
                        val cfg = PendingRoomConfig(
                            roomName = roomName,
                            mode = mode,
                            teamCount = teamCount,
                            teamNames = teamNames,
                            answerSec = answerSec,
                            cooldownSec = cooldownSec,
                            targetScore = targetScore,
                            connectionMode = connMode,
                            relayUrl = relayUrl
                        )
                        fun proceed() {
                            if (needsNotificationPermissionPrompt()) {
                                pendingRestore = false
                                pendingRoom = cfg
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                launchRefereeRoom(cfg)
                            }
                        }
                        if (connMode == RoomConnectionMode.ONLINE && relayHealthState != RelayHealthState.READY) {
                            quizViewModel.checkRelayHealth(relayUrl) {
                                proceed()
                            }
                        } else {
                            proceed()
                        }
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

@Composable
private fun ActiveCloudSyncBridge(
    account: SignedInAccount,
    quizViewModel: QuizViewModel,
    cloudMatchViewModel: CloudMatchViewModel,
    localMatchHistory: List<MatchHistoryRecord>,
    selectedSoundStyle: BuzzerSoundStyle,
    pendingCloudDeletes: Set<String>,
    pendingCloudClearAll: Boolean,
    onFlushedDeletes: () -> Unit,
    onFlushedClearAll: () -> Unit
): CloudSyncUiSnapshot {
    val cloudProfileState by cloudMatchViewModel.profileState.collectAsStateWithLifecycle()
    val cloudHistoryState by cloudMatchViewModel.historyState.collectAsStateWithLifecycle()
    val syncBusy by cloudMatchViewModel.syncBusy.collectAsStateWithLifecycle()
    val actionError by cloudMatchViewModel.actionError.collectAsStateWithLifecycle()

    var syncedInitialProfile by remember(account.uid) { mutableStateOf(false) }

    LaunchedEffect(cloudProfileState) {
        val state = cloudProfileState
        if (state is CloudUiState.Success && !syncedInitialProfile) {
            syncedInitialProfile = true
            val remote = state.data
            if (remote == null) {
                cloudMatchViewModel.syncUserProfile(
                    displayName = account.displayName,
                    preferredPlayerName = quizViewModel.savedPlayerName,
                    soundStyle = selectedSoundStyle
                )
            } else {
                quizViewModel.applyCloudProfileDefaults(
                    preferredPlayerName = remote.preferredPlayerName,
                    soundStyle = remote.resolvedSoundStyle()
                )
            }
        }
    }

    LaunchedEffect(pendingCloudClearAll, pendingCloudDeletes.size, cloudMatchViewModel) {
        if (pendingCloudClearAll) {
            cloudMatchViewModel.clearCloudHistory()
            onFlushedClearAll()
        } else if (pendingCloudDeletes.isNotEmpty()) {
            val copy = pendingCloudDeletes.toList()
            onFlushedDeletes()
            copy.forEach { cloudMatchViewModel.deleteCloudMatch(it) }
        }
    }

    LaunchedEffect(cloudHistoryState, localMatchHistory) {
        val state = cloudHistoryState
        if (state is CloudUiState.Success) {
            val cloudIds = state.data.map { it.id }.toSet()
            cloudMatchViewModel.syncMissingLocalMatches(
                localRecords = localMatchHistory,
                existingCloudIds = cloudIds
            )
        }
    }

    LaunchedEffect(quizViewModel, cloudMatchViewModel) {
        launch {
            quizViewModel.latestRecordedMatch.collect { record ->
                cloudMatchViewModel.syncMatchRecord(record)
            }
        }
        launch {
            quizViewModel.deletedMatchIdEvents.collect { matchId ->
                cloudMatchViewModel.deleteCloudMatch(matchId)
            }
        }
        launch {
            quizViewModel.clearedHistoryEvents.collect {
                cloudMatchViewModel.clearCloudHistory()
            }
        }
        launch {
            quizViewModel.profileChangedEvents.collect { (playerName, style) ->
                cloudMatchViewModel.syncUserProfile(
                    displayName = account.displayName,
                    preferredPlayerName = playerName,
                    soundStyle = style
                )
            }
        }
    }

    val mergedHistory = remember(localMatchHistory, cloudHistoryState) {
        val localById = localMatchHistory.associateBy { it.id }
        val cloudRecords = (cloudHistoryState as? CloudUiState.Success)?.data
            ?.map { it.toLocalMatchHistoryRecord() }
            .orEmpty()
        val combined = LinkedHashMap<String, MatchHistoryRecord>()
        localMatchHistory.forEach { combined[it.id] = it }
        cloudRecords.forEach { cloudRec ->
            if (!localById.containsKey(cloudRec.id)) {
                combined[cloudRec.id] = cloudRec
            }
        }
        combined.values.sortedByDescending { it.timestampMs }
    }

    val error = remember(actionError, cloudHistoryState) {
        actionError ?: (cloudHistoryState as? CloudUiState.Error)?.message
    }

    return CloudSyncUiSnapshot(
        mergedHistory = mergedHistory,
        isSyncing = syncBusy,
        error = error
    )
}
