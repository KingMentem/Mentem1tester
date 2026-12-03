package com.example.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Coordinates strictly lazy, optional Google Sign-In state.
 * Never initializes Firebase.auth at app launch or during live gameplay.
 */
class CloudSessionController(
    private val authGateway: AuthSessionGateway,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val _signedInAccount = MutableStateFlow<SignedInAccount?>(null)
    val signedInAccount: StateFlow<SignedInAccount?> = _signedInAccount.asStateFlow()

    private val _isSigningIn = MutableStateFlow(false)
    val isSigningIn: StateFlow<Boolean> = _isSigningIn.asStateFlow()

    private val _signInNotice = MutableStateFlow<String?>(null)
    val signInNotice: StateFlow<String?> = _signInNotice.asStateFlow()

    private var hasCheckedExistingSession = false

    suspend fun restoreIfEligibleOnHome(
        context: Context,
        isOnHomeScreen: Boolean,
        isLiveQuestion: Boolean
    ) {
        if (!isOnHomeScreen || isLiveQuestion || _signedInAccount.value != null || hasCheckedExistingSession) {
            return
        }
        hasCheckedExistingSession = true
        val restored = withContext(ioDispatcher) {
            if (authGateway.hasPersistedSessionHint(context)) {
                authGateway.readSignedInAccountSafely(context)
            } else {
                null
            }
        }
        if (restored != null) {
            _signedInAccount.value = restored
        }
    }

    suspend fun startSignInOnDemand(context: Context): SignInResult {
        if (_isSigningIn.value) return SignInResult.Cancelled
        _signInNotice.value = null
        _isSigningIn.value = true
        return try {
            when (val result = authGateway.signInInteractive(context)) {
                is SignInResult.Success -> {
                    _signedInAccount.value = result.account
                    result
                }
                is SignInResult.Cancelled -> result
                is SignInResult.UnavailableOrFailed -> {
                    _signInNotice.value = result.userMessage
                    result
                }
            }
        } finally {
            _isSigningIn.value = false
        }
    }

    suspend fun signOut(context: Context) {
        authGateway.signOut(context)
        _signedInAccount.value = null
        _signInNotice.value = null
    }

    fun dismissSignInNotice() {
        _signInNotice.value = null
    }
}
