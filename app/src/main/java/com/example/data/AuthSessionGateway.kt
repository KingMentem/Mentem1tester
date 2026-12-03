package com.example.data

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

data class SignedInAccount(
    val uid: String,
    val displayName: String?,
    val email: String?
)

sealed interface SignInResult {
    data class Success(val account: SignedInAccount) : SignInResult
    data object Cancelled : SignInResult
    data class UnavailableOrFailed(val userMessage: String) : SignInResult
}

interface AuthSessionGateway {
    fun hasPersistedSessionHint(context: Context): Boolean
    suspend fun readSignedInAccountSafely(context: Context): SignedInAccount?
    suspend fun signInInteractive(context: Context): SignInResult
    suspend fun signOut(context: Context)
    fun observeAuthState(onChanged: (SignedInAccount?) -> Unit): () -> Unit
}

class FirebaseAuthSessionGateway(
    private val appPrefsProvider: (Context) -> AppPreferences = { AppPreferences(it) }
) : AuthSessionGateway {

    override fun hasPersistedSessionHint(context: Context): Boolean {
        val prefs = appPrefsProvider(context.applicationContext)
        if (prefs.cloudBackupEnabled) return true
        // Fallback check for upgrades from earlier versions without initializing Firebase.auth.
        return runCatching {
            val sharedPrefsDir = File(context.applicationContext.applicationInfo.dataDir, "shared_prefs")
            sharedPrefsDir.listFiles()
                ?.any { file ->
                    file.name.startsWith("com.google.firebase.auth") &&
                        file.isFile &&
                        file.length() > 64L &&
                        file.readText().contains("FIREBASE_USER")
                } == true
        }.getOrDefault(false)
    }

    override suspend fun readSignedInAccountSafely(context: Context): SignedInAccount? =
        withContext(Dispatchers.IO) {
            runCatching {
                val user = Firebase.auth.currentUser
                if (user != null) {
                    appPrefsProvider(context.applicationContext).cloudBackupEnabled = true
                }
                user?.toSignedInAccount()
            }.getOrElse { err ->
                Log.w("AuthGateway", "Lazy Firebase.auth read unavailable", err)
                null
            }
        }

    override suspend fun signInInteractive(context: Context): SignInResult {
        val signInOption = runCatching {
            GetSignInWithGoogleOption.Builder(
                context.getString(R.string.default_web_client_id)
            ).build()
        }.getOrElse { err ->
            Log.w("AuthGateway", "Google sign-in configuration unavailable", err)
            return SignInResult.UnavailableOrFailed(
                "خدمة تسجيل الدخول غير مهيأة حالياً — يمكنك اللعب بشكل طبيعي بدون حساب."
            )
        }

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val credentialManager = CredentialManager.create(context)
            val result = credentialManager.getCredential(request = request, context = context)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user ?: Firebase.auth.currentUser
                if (user != null) {
                    appPrefsProvider(context.applicationContext).cloudBackupEnabled = true
                    SignInResult.Success(user.toSignedInAccount())
                } else {
                    SignInResult.UnavailableOrFailed("تعذر إتمام تسجيل الدخول، يمكنك متابعة اللعب بدون حساب.")
                }
            } else {
                SignInResult.UnavailableOrFailed("تعذر قراءة بيانات حساب Google.")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: GetCredentialCancellationException) {
            Log.w("AuthGateway", "User cancelled optional Google Sign-In")
            SignInResult.Cancelled
        } catch (_: NoCredentialException) {
            SignInResult.UnavailableOrFailed(
                "لا يوجد حساب Google أو خدمات Google Play مفعّلة على هذا الجهاز."
            )
        } catch (e: GetCredentialException) {
            Log.w("AuthGateway", "CredentialManager failed", e)
            SignInResult.UnavailableOrFailed(
                "تعذر الاتصال بحساب Google حالياً — يمكنك الاستمرار في اللعب دون تسجيل."
            )
        } catch (t: Throwable) {
            Log.e("AuthGateway", "Optional Firebase sign-in failed", t)
            SignInResult.UnavailableOrFailed(
                "لا تتوفر خدمات Google Play أو الاتصال حالياً — يمكنك اللعب بدون تسجيل."
            )
        }
    }

    override suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            appPrefsProvider(context.applicationContext).cloudBackupEnabled = false
            runCatching {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            }.onFailure {
                Log.w("AuthGateway", "Clear credential state skipped", it)
            }
            runCatching {
                Firebase.auth.signOut()
            }.onFailure {
                Log.w("AuthGateway", "Firebase signOut skipped", it)
            }
        }
    }

    override fun observeAuthState(onChanged: (SignedInAccount?) -> Unit): () -> Unit {
        return runCatching<() -> Unit> {
            val auth = Firebase.auth
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                onChanged(firebaseAuth.currentUser?.toSignedInAccount())
            }
            auth.addAuthStateListener(listener)
            val cleanup: () -> Unit = { auth.removeAuthStateListener(listener) }
            cleanup
        }.getOrElse { err ->
            Log.w("AuthGateway", "observeAuthState unavailable", err)
            val noop: () -> Unit = {}
            noop
        }
    }

    private fun FirebaseUser.toSignedInAccount(): SignedInAccount = SignedInAccount(
        uid = uid,
        displayName = displayName,
        email = email
    )
}
