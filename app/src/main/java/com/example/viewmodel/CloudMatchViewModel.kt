package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CloudMatchStore
import com.example.model.BuzzerSoundStyle
import com.example.model.CloudMatchRecord
import com.example.model.MatchHistoryRecord
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String, val isRetryable: Boolean = true) : CloudUiState<Nothing>
}

class CloudMatchViewModel(
    private val repository: CloudMatchStore,
    private val currentUserId: String
) : ViewModel() {

    val profileState: StateFlow<CloudUiState<UserProfile?>> =
        repository.observeProfile(currentUserId)
            .map<UserProfile?, CloudUiState<UserProfile?>> { profile ->
                CloudUiState.Success(profile)
            }
            .catch { exception ->
                val rootFirestore =
                    (exception as? CancellationException)?.cause as? FirebaseFirestoreException
                        ?: (exception as? FirebaseFirestoreException)
                when {
                    rootFirestore != null -> emit(
                        CloudUiState.Error(
                            message = mapErrorMessage(rootFirestore),
                            isRetryable = rootFirestore.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
                        )
                    )
                    exception is CancellationException -> throw exception
                    else -> emit(CloudUiState.Error("تعذر تحميل الملف السحابي"))
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = CloudUiState.Loading
            )

    val historyState: StateFlow<CloudUiState<List<CloudMatchRecord>>> =
        repository.observeMatchHistory(currentUserId)
            .map<List<CloudMatchRecord>, CloudUiState<List<CloudMatchRecord>>> { records ->
                CloudUiState.Success(records)
            }
            .catch { exception ->
                val rootFirestore =
                    (exception as? CancellationException)?.cause as? FirebaseFirestoreException
                        ?: (exception as? FirebaseFirestoreException)
                when {
                    rootFirestore != null -> emit(
                        CloudUiState.Error(
                            message = mapErrorMessage(rootFirestore),
                            isRetryable = rootFirestore.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
                        )
                    )
                    exception is CancellationException -> throw exception
                    else -> emit(CloudUiState.Error("تعذر تحميل سجل المباريات السحابي"))
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = CloudUiState.Loading
            )

    private val _syncBusy = MutableStateFlow(false)
    val syncBusy: StateFlow<Boolean> = _syncBusy.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    fun syncUserProfile(
        displayName: String?,
        preferredPlayerName: String?,
        soundStyle: BuzzerSoundStyle
    ) {
        viewModelScope.launch {
            repository.upsertUserProfile(displayName, preferredPlayerName, soundStyle)
                .onFailure { _actionError.value = "تعذر تحديث ملفك السحابي" }
        }
    }

    fun syncMatchRecord(record: MatchHistoryRecord) {
        viewModelScope.launch {
            _syncBusy.value = true
            try {
                repository.saveMatchRecord(record)
                    .onFailure { _actionError.value = "تعذر حفظ المباراة سحابياً" }
            } finally {
                _syncBusy.value = false
            }
        }
    }

    fun syncMissingLocalMatches(
        localRecords: List<MatchHistoryRecord>,
        existingCloudIds: Set<String>
    ) {
        val pending = localRecords.filterNot { existingCloudIds.contains(it.id) }.take(15)
        if (pending.isEmpty()) return
        viewModelScope.launch {
            _syncBusy.value = true
            try {
                for (record in pending) {
                    repository.saveMatchRecord(record)
                }
            } finally {
                _syncBusy.value = false
            }
        }
    }

    fun deleteCloudMatch(matchId: String) {
        viewModelScope.launch {
            repository.deleteMatchRecord(matchId)
                .onFailure { _actionError.value = "تعذر حذف المباراة من السحابة" }
        }
    }

    fun clearCloudHistory() {
        viewModelScope.launch {
            repository.clearAllMatchHistory()
                .onFailure { _actionError.value = "تعذر مسح السجل السحابي" }
        }
    }

    fun dismissError() {
        _actionError.value = null
    }

    private fun mapErrorMessage(ex: FirebaseFirestoreException): String = when (ex.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "لا توجد صلاحية لعرض السجل السحابي."
        FirebaseFirestoreException.Code.UNAVAILABLE -> "السحابة غير متاحة حالياً — يعمل السجل محلياً."
        else -> "تعذر المزامنة مع السحابة."
    }
}
