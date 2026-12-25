package com.stefsav.muscutracker.chat

import android.content.Context
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

private const val FIREBASE_DB_URL =
    "https://muscu-tracker-4ba18-default-rtdb.europe-west1.firebasedatabase.app"

data class ChatDirectoryEntry(
    val senderId: String = "",
    val displayName: String = "Athlète",
    val updatedAtMs: Long = 0L,
    val avatarBase64: String? = null
)

fun List<ChatDirectoryEntry>.cacheAvatars(context: Context) {
    forEach { entry ->
        cacheSenderAvatar(context, entry.senderId, entry.avatarBase64)
    }
}

class ChatDirectoryRepository(
    private val database: FirebaseDatabase = FirebaseDatabase.getInstance(FIREBASE_DB_URL)
) {
    private val directoryRef = database.reference.child("chat_directory")

    suspend fun publishMember(
        senderId: String,
        displayName: String,
        nowMs: Long = System.currentTimeMillis(),
        avatarBase64: String? = null
    ): Result<Unit> = runCatching {
        val cleanId = senderId.trim()
        if (cleanId.isBlank()) return@runCatching
        val cleanName = displayName.trim().ifBlank { "Athlète" }.take(32)
        val payload = mutableMapOf<String, Any>(
            "senderId" to cleanId,
            "displayName" to cleanName,
            "updatedAtMs" to nowMs
        )
        avatarBase64?.takeIf { it.isNotBlank() }?.let {
            payload["avatarBase64"] = it
        }
        directoryRef.child(cleanId).setValue(payload).await()
    }

    fun observeMembers(excludeSenderId: String = ""): Flow<List<ChatDirectoryEntry>> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val entries = snapshot.children.mapNotNull { child ->
                    val senderId = child.child("senderId").getValue(String::class.java)
                        ?.trim()
                        .orEmpty()
                        .ifBlank { child.key.orEmpty() }
                    if (senderId.isBlank() || senderId == excludeSenderId) return@mapNotNull null

                    val displayName = child.child("displayName").getValue(String::class.java)
                        ?.trim()
                        .orEmpty()
                        .ifBlank { "Athlète" }
                    val updatedAtMs = child.child("updatedAtMs").getValue(Long::class.java) ?: 0L
                    val avatarBase64 = child.child("avatarBase64")
                        .getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }

                    ChatDirectoryEntry(
                        senderId = senderId,
                        displayName = displayName,
                        updatedAtMs = updatedAtMs,
                        avatarBase64 = avatarBase64
                    )
                }.sortedByDescending { it.updatedAtMs }

                trySend(entries)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        directoryRef.addValueEventListener(listener)
        awaitClose { directoryRef.removeEventListener(listener) }
    }
}
