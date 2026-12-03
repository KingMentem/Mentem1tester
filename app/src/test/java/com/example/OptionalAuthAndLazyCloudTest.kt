package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthSessionGateway
import com.example.data.CloudMatchStore
import com.example.data.CloudSessionController
import com.example.data.SignInResult
import com.example.data.SignedInAccount
import com.example.model.BuzzerSoundStyle
import com.example.model.CloudMatchRecord
import com.example.model.GameMode
import com.example.model.MatchHistoryRecord
import com.example.model.UserProfile
import com.example.ui.theme.QuizBuzzerTheme
import com.example.viewmodel.QuizViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeAuthSessionGateway(
    var persistedHint: Boolean = false,
    var restoredAccount: SignedInAccount? = null,
    var nextSignInResult: SignInResult = SignInResult.Cancelled
) : AuthSessionGateway {
    @Volatile var hintCheckCount = 0
    @Volatile var readAccountCount = 0
    @Volatile var interactiveSignInCount = 0
    @Volatile var signOutCount = 0

    override fun hasPersistedSessionHint(context: Context): Boolean {
        hintCheckCount++
        return persistedHint
    }

    override suspend fun readSignedInAccountSafely(context: Context): SignedInAccount? {
        readAccountCount++
        return restoredAccount
    }

    override suspend fun signInInteractive(context: Context): SignInResult {
        interactiveSignInCount++
        if (nextSignInResult is SignInResult.Success) {
            persistedHint = true
            restoredAccount = (nextSignInResult as SignInResult.Success).account
        }
        return nextSignInResult
    }

    override suspend fun signOut(context: Context) {
        signOutCount++
        persistedHint = false
        restoredAccount = null
    }

    override fun observeAuthState(onChanged: (SignedInAccount?) -> Unit): () -> Unit = {}
}

private class FakeCloudMatchStore : CloudMatchStore {
    val profileFlow = MutableStateFlow<UserProfile?>(null)
    val historyFlow = MutableStateFlow<List<CloudMatchRecord>>(emptyList())
    val savedMatches = mutableListOf<MatchHistoryRecord>()
    var upsertProfileCount = 0

    override fun observeProfile(userId: String): Flow<UserProfile?> = profileFlow
    override fun observeMatchHistory(userId: String): Flow<List<CloudMatchRecord>> = historyFlow

    override suspend fun upsertUserProfile(
        displayName: String?,
        preferredPlayerName: String?,
        soundStyle: BuzzerSoundStyle
    ): Result<Unit> {
        upsertProfileCount++
        profileFlow.value = UserProfile(
            id = "uid_fake",
            userId = "uid_fake",
            displayName = displayName ?: "لاعب",
            preferredPlayerName = preferredPlayerName ?: "",
            soundStyle = soundStyle.name
        )
        return Result.success(Unit)
    }

    override suspend fun saveMatchRecord(record: MatchHistoryRecord): Result<Unit> {
        savedMatches.add(record)
        return Result.success(Unit)
    }

    override suspend fun deleteMatchRecord(matchId: String): Result<Unit> = Result.success(Unit)
    override suspend fun clearAllMatchHistory(): Result<Unit> = Result.success(Unit)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OptionalAuthAndLazyCloudTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `lazy restore never runs during live question or without persisted hint`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeAuth = FakeAuthSessionGateway(
            persistedHint = true,
            restoredAccount = SignedInAccount("uid_1", "أحمد", "ahmed@example.com")
        )
        val controller = CloudSessionController(fakeAuth)

        // During a live question or off Home: must NOT touch auth.
        controller.restoreIfEligibleOnHome(context, isOnHomeScreen = false, isLiveQuestion = false)
        controller.restoreIfEligibleOnHome(context, isOnHomeScreen = true, isLiveQuestion = true)
        assertEquals(0, fakeAuth.hintCheckCount)
        assertEquals(0, fakeAuth.readAccountCount)
        assertNull(controller.signedInAccount.value)

        // When no persisted hint exists on Home: must NOT read Firebase.auth.
        val cleanAuth = FakeAuthSessionGateway(persistedHint = false)
        val cleanController = CloudSessionController(cleanAuth)
        cleanController.restoreIfEligibleOnHome(context, isOnHomeScreen = true, isLiveQuestion = false)
        assertEquals(1, cleanAuth.hintCheckCount)
        assertEquals(0, cleanAuth.readAccountCount)
        assertNull(cleanController.signedInAccount.value)

        // When persisted hint is true on Home and NOT in a live question: restores lazily.
        controller.restoreIfEligibleOnHome(context, isOnHomeScreen = true, isLiveQuestion = false)
        assertEquals(1, fakeAuth.readAccountCount)
        assertEquals("uid_1", controller.signedInAccount.value?.uid)
    }

    @Test
    fun `app opens straight to Home without sign-in and CloudMatchViewModel is absent while signed out`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = QuizViewModel(app)
        val fakeAuth = FakeAuthSessionGateway(persistedHint = false)
        var cloudStoreCreations = 0
        var cloudVmActive = false

        try {
            composeRule.setContent {
                QuizBuzzerTheme {
                    MentemAppContent(
                        quizViewModel = vm,
                        authGateway = fakeAuth,
                        cloudStoreFactory = {
                            cloudStoreCreations++
                            FakeCloudMatchStore()
                        },
                        onCloudViewModelLifecycleChange = { active -> cloudVmActive = active }
                    )
                }
            }

            composeRule.onNodeWithTag("home_referee_card").assertIsDisplayed()
            composeRule.onNodeWithTag("home_player_card").assertIsDisplayed()
            composeRule.onNodeWithTag("home_cloud_backup_entry").performScrollTo().assertIsDisplayed()

            assertEquals(0, fakeAuth.readAccountCount)
            assertEquals(0, fakeAuth.interactiveSignInCount)
            assertEquals(0, cloudStoreCreations)
            assertFalse(cloudVmActive)

            // Player can navigate to Join Room immediately without signing in.
            composeRule.onNodeWithTag("home_player_card").performScrollTo().performClick()
            composeRule.onNodeWithTag("room_code_input").performScrollTo().assertIsDisplayed()
        } finally {
            vm.shutdownForSignOut()
        }
    }

    @Test
    fun `settings save entry triggers sign-in on demand and failure never blocks gameplay`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = QuizViewModel(app)
        val fakeAuth = FakeAuthSessionGateway(
            persistedHint = false,
            nextSignInResult = SignInResult.UnavailableOrFailed("لا تتوفر خدمات Google Play حالياً")
        )
        val fakeStore = FakeCloudMatchStore()
        var cloudStoreCreations = 0
        var cloudVmActive = false

        try {
            composeRule.setContent {
                QuizBuzzerTheme {
                    MentemAppContent(
                        quizViewModel = vm,
                        authGateway = fakeAuth,
                        cloudStoreFactory = {
                            cloudStoreCreations++
                            fakeStore
                        },
                        onCloudViewModelLifecycleChange = { active -> cloudVmActive = active }
                    )
                }
            }

            // Open Settings dialog and tap "حفظ ملفي وسجلي"
            composeRule.onNodeWithTag("home_settings_button").performClick()
            composeRule.onNodeWithTag("settings_save_profile_entry").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_save_profile_entry").performClick()
            composeRule.waitForIdle()

            assertEquals(1, fakeAuth.interactiveSignInCount)
            assertFalse(cloudVmActive)
            assertEquals(0, cloudStoreCreations)
            composeRule.onNodeWithTag("cloud_status_notice").performScrollTo().assertIsDisplayed()

            // Primary game buttons remain completely usable.
            composeRule.onNodeWithTag("home_referee_card").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("home_player_card").performScrollTo().assertIsDisplayed()

            // Now simulate successful Google Sign-In on demand.
            fakeAuth.nextSignInResult = SignInResult.Success(
                SignedInAccount(uid = "uid_fake", displayName = "سارة", email = "sara@example.com")
            )
            composeRule.onNodeWithTag("home_cloud_backup_entry").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) { cloudVmActive }

            assertEquals(2, fakeAuth.interactiveSignInCount)
            assertTrue(cloudVmActive)
            assertEquals(1, cloudStoreCreations)
            composeRule.onNodeWithText("حسابي: سارة").performScrollTo().assertIsDisplayed()

            // Sign out from Settings destroys CloudMatchViewModel.
            composeRule.onNodeWithTag("home_settings_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("sign_out_button").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) { !cloudVmActive }

            assertEquals(1, fakeAuth.signOutCount)
            assertFalse(cloudVmActive)
            composeRule.onNodeWithText("حفظ ملفي وسجلي").performScrollTo().assertIsDisplayed()
        } finally {
            vm.shutdownForSignOut()
        }
    }

    @Test
    fun `signed-in state restores lazily on Home when persisted hint exists`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = QuizViewModel(app)
        val fakeAuth = FakeAuthSessionGateway(
            persistedHint = true,
            restoredAccount = SignedInAccount(uid = "uid_bg", displayName = "خالد", email = "k@example.com")
        )
        val fakeStore = FakeCloudMatchStore()
        var cloudVmActive = false

        try {
            composeRule.setContent {
                QuizBuzzerTheme {
                    MentemAppContent(
                        quizViewModel = vm,
                        authGateway = fakeAuth,
                        cloudStoreFactory = { fakeStore },
                        onCloudViewModelLifecycleChange = { active -> cloudVmActive = active }
                    )
                }
            }
            var attempts = 0
            while (!(fakeAuth.readAccountCount == 1 && cloudVmActive) && attempts < 100) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                composeRule.waitForIdle()
                if (fakeAuth.readAccountCount == 1 && cloudVmActive) break
                Thread.sleep(20)
                attempts++
            }

            assertEquals(1, fakeAuth.readAccountCount)
            assertTrue(cloudVmActive)
            assertEquals(GameMode.TEAMS, vm.savedGameMode)
            composeRule.onNodeWithText("حسابي: خالد").performScrollTo().assertIsDisplayed()
        } finally {
            vm.shutdownForSignOut()
        }
    }
}
