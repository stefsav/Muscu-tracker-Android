package com.stefsav.muscutracker.chat

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

private const val LIVE_ATHLETE_DB_URL =
    "https://muscu-tracker-4ba18-default-rtdb.europe-west1.firebasedatabase.app"

data class LiveSessionSnapshot(
    val senderId: String = "",
    val active: Boolean = false,
    val workoutTitle: String = "",
    val currentExercise: String = "",
    val feedbackNote: String = "",
    val recentNotes: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class AthleteRecordEntry(
    val id: String = "",
    val label: String = "",
    val value: String = "",
    val unit: String = "",
    val achievedAtMs: Long = 0L
)

class LiveAthleteRepository(
    private val database: FirebaseDatabase = FirebaseDatabase.getInstance(LIVE_ATHLETE_DB_URL)
) {
    private val sessionsRef = database.reference.child("live_sessions")
    private val recordsRef = database.reference.child("records")

    fun observeLiveSession(senderId: String): Flow<LiveSessionSnapshot> = callbackFlow {
        val cleanId = senderId.trim()
        if (cleanId.isBlank()) {
            trySend(LiveSessionSnapshot())
            close()
            return@callbackFlow
        }

        val ref = sessionsRef.child(cleanId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val active = snapshot.child("active").getValue(Boolean::class.java) ?: false
                val workoutTitle = snapshot.child("workoutTitle").getValue(String::class.java)
                    ?.trim().orEmpty()
                val currentExercise = snapshot.child("currentExercise").getValue(String::class.java)
                    ?.trim().orEmpty()
                val feedbackNote = snapshot.child("feedbackNote").getValue(String::class.java)
                    ?.trim().orEmpty()
                val updatedAtMs = snapshot.child("updatedAtMs").getValue(Long::class.java) ?: 0L

                val notes = snapshot.child("recentNotes").children
                    .mapNotNull { it.getValue(String::class.java)?.trim()?.takeIf(String::isNotBlank) }
                    .take(5)

                trySend(
                    LiveSessionSnapshot(
                        senderId = cleanId,
                        active = active,
                        workoutTitle = workoutTitle,
                        currentExercise = currentExercise,
                        feedbackNote = feedbackNote,
                        recentNotes = notes,
                        updatedAtMs = updatedAtMs
                    )
                )
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeRecords(senderId: String, limit: Int = 20): Flow<List<AthleteRecordEntry>> = callbackFlow {
        val cleanId = senderId.trim()
        if (cleanId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val ref = recordsRef.child(cleanId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val items = snapshot.children.mapNotNull { child ->
                    val label = child.child("label").getValue(String::class.java)?.trim().orEmpty()
                    val value = child.child("value").getValue(String::class.java)?.trim().orEmpty()
                    if (label.isBlank() || value.isBlank()) return@mapNotNull null

                    val unit = child.child("unit").getValue(String::class.java)?.trim().orEmpty()
                    val achievedAtMs = child.child("achievedAtMs").getValue(Long::class.java) ?: 0L
                    AthleteRecordEntry(
                        id = child.key.orEmpty(),
                        label = label,
                        value = value,
                        unit = unit,
                        achievedAtMs = achievedAtMs
                    )
                }
                    .sortedByDescending { it.achievedAtMs }
                    .take(limit)

                trySend(items)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    suspend fun publishSessionUpdate(
        senderId: String,
        active: Boolean,
        workoutTitle: String,
        currentExercise: String = "",
        feedbackNote: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): Result<Unit> = runCatching {
        val cleanId = senderId.trim()
        if (cleanId.isBlank()) return@runCatching

        val userRef = sessionsRef.child(cleanId)
        val existingNotes = try {
            userRef.child("recentNotes").get().await().children
                .mapNotNull { it.getValue(String::class.java)?.trim()?.takeIf(String::isNotBlank) }
        } catch (_: Exception) {
            emptyList()
        }

        val cleanNote = feedbackNote.trim().take(240)
        val updatedNotes = if (cleanNote.isNotBlank()) {
            (listOf(cleanNote) + existingNotes.filterNot { it == cleanNote }).take(5)
        } else {
            existingNotes.take(5)
        }

        val payload = mapOf<String, Any>(
            "active" to active,
            "workoutTitle" to workoutTitle.trim().take(80),
            "currentExercise" to currentExercise.trim().take(80),
            "feedbackNote" to cleanNote,
            "recentNotes" to updatedNotes,
            "updatedAtMs" to nowMs
        )
        userRef.setValue(payload).await()
    }

    suspend fun publishRecord(
        senderId: String,
        recordId: String,
        label: String,
        value: String,
        unit: String = "",
        achievedAtMs: Long = System.currentTimeMillis()
    ): Result<Unit> = runCatching {
        val cleanId = senderId.trim()
        val cleanRecordId = recordId.trim()
        if (cleanId.isBlank() || cleanRecordId.isBlank()) return@runCatching

        val payload = mapOf<String, Any>(
            "label" to label.trim().take(80),
            "value" to value.trim().take(32),
            "unit" to unit.trim().take(16),
            "achievedAtMs" to achievedAtMs
        )
        recordsRef.child(cleanId).child(cleanRecordId).setValue(payload).await()
    }
}
