package com.example.data

import android.content.Context
import com.example.R
import com.example.model.BuzzerSoundStyle
import com.example.model.CloudMatchRecord
import com.example.model.MatchHistoryRecord
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface CloudMatchStore {
    fun observeProfile(userId: String): Flow<UserProfile?>
    fun observeMatchHistory(userId: String): Flow<List<CloudMatchRecord>>
    suspend fun upsertUserProfile(
        displayName: String?,
        preferredPlayerName: String?,
        soundStyle: BuzzerSoundStyle
    ): Result<Unit>
    suspend fun saveMatchRecord(record: MatchHistoryRecord): Result<Unit>
    suspend fun deleteMatchRecord(matchId: String): Result<Unit>
    suspend fun clearAllMatchHistory(): Result<Unit>
}

class CloudMatchRepository(
    private val db: FirebaseFirestore,
    private val userIdProvider: () -> String?
) : CloudMatchStore {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        userIdProvider = { runCatching { Firebase.auth.currentUser?.uid }.getOrNull() }
    )

    private fun requireUserId(): String =
        userIdProvider()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("المستخدم غير مسجل الدخول")

    private fun sanitizeDocId(rawId: String, fallbackPrefix: String): String {
        val replaced = rawId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val nonEmpty = replaced.ifBlank { fallbackPrefix }
        return nonEmpty.take(128)
    }

    override fun observeProfile(userId: String): Flow<UserProfile?> {
        val validUid = sanitizeDocId(userId, "user")
        val path = "users/$validUid"
        return db.collection("users")
            .document(validUid)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) {
                    null
                } else {
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
            }
            .catch { exception ->
                if (exception is CancellationException) throw exception
                handleFirestoreError(exception, OperationType.GET, path)
                throw exception
            }
    }

    override fun observeMatchHistory(userId: String): Flow<List<CloudMatchRecord>> {
        val validUid = sanitizeDocId(userId, "user")
        val path = "users/$validUid/match_history"
        return db.collection("users")
            .document(validUid)
            .collection("match_history")
            .orderBy("playedAtMs", Query.Direction.DESCENDING)
            .limit(MAX_CLOUD_HISTORY)
            .snapshots()
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc ->
                    doc.toObject(
                        CloudMatchRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
            }
            .catch { exception ->
                if (exception is CancellationException) throw exception
                handleFirestoreError(exception, OperationType.LIST, path)
                throw exception
            }
    }

    override suspend fun upsertUserProfile(
        displayName: String?,
        preferredPlayerName: String?,
        soundStyle: BuzzerSoundStyle
    ): Result<Unit> {
        val uid = try {
            sanitizeDocId(requireUserId(), "user")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid"
        val docRef = db.collection("users").document(uid)
        return try {
            db.runTransaction { transaction ->
                val snap = transaction.get(docRef)
                if (!snap.exists()) {
                    transaction.set(
                        docRef,
                        UserProfile.toCreateMap(
                            userId = uid,
                            displayName = displayName,
                            preferredPlayerName = preferredPlayerName,
                            soundStyle = soundStyle
                        )
                    )
                } else {
                    transaction.update(
                        docRef,
                        UserProfile.toUpdateMap(
                            displayName = displayName,
                            preferredPlayerName = preferredPlayerName,
                            soundStyle = soundStyle
                        )
                    )
                }
                null
            }.await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveMatchRecord(record: MatchHistoryRecord): Result<Unit> {
        val uid = try {
            sanitizeDocId(requireUserId(), "user")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docId = sanitizeDocId(record.id, "m_${record.timestampMs.coerceAtLeast(1L)}")
        val path = "users/$uid/match_history/$docId"
        val docRef = db.collection("users")
            .document(uid)
            .collection("match_history")
            .document(docId)

        return try {
            db.runTransaction { transaction ->
                val snap = transaction.get(docRef)
                if (!snap.exists()) {
                    transaction.set(docRef, CloudMatchRecord.toCreateMap(uid, record))
                } else {
                    transaction.update(docRef, CloudMatchRecord.toUpdateMap(uid, record))
                }
                null
            }.await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteMatchRecord(matchId: String): Result<Unit> {
        val uid = try {
            sanitizeDocId(requireUserId(), "user")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docId = sanitizeDocId(matchId, "m_delete")
        val path = "users/$uid/match_history/$docId"
        return try {
            db.collection("users")
                .document(uid)
                .collection("match_history")
                .document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun clearAllMatchHistory(): Result<Unit> {
        val uid = try {
            sanitizeDocId(requireUserId(), "user")
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/match_history"
        return try {
            val colRef = db.collection("users")
                .document(uid)
                .collection("match_history")
            val docs = colRef.limit(MAX_CLOUD_HISTORY).get().await().documents
            if (docs.isNotEmpty()) {
                val batch = db.batch()
                docs.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        private const val MAX_CLOUD_HISTORY = 40L
    }
}
