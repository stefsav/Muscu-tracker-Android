package com.stefsav.muscutracker.chat

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

private const val PRIVATE_CHAT_DB_URL =
    "https://muscu-tracker-4ba18-default-rtdb.europe-west1.firebasedatabase.app"

class FirebasePrivateChatRepository(
    private val database: FirebaseDatabase = FirebaseDatabase.getInstance(PRIVATE_CHAT_DB_URL)
) {
    private val rootRef = database.reference.child("private_chats")

    private fun sanitizeKey(raw: String): String =
        raw.trim().replace(Regex("""[.#$\[\]/]"""), "_")

    fun threadIdFor(userA: String, userB: String): String {
        val a = sanitizeKey(userA)
        val b = sanitizeKey(userB)
        return listOf(a, b).sorted().joinToString("_")
    }

    suspend fun sendPrivateMessage(
        senderId: String,
        recipientId: String,
        message: ChatMessage
    ): Result<Unit> = runCatching {
        val cleanSender = sanitizeKey(senderId)
        val cleanRecipient = sanitizeKey(recipientId)
        require(cleanSender.isNotBlank() && cleanRecipient.isNotBlank()) {
            "ID expéditeur ou destinataire manquant"
        }

        val threadId = threadIdFor(cleanSender, cleanRecipient)
        val msgId = sanitizeKey(message.id).ifBlank {
            rootRef.child(threadId).child("messages").push().key ?: error("Clé message invalide")
        }

        val payload = buildMap<String, Any> {
            put("id", msgId)
            put("senderId", cleanSender)
            put("recipientId", cleanRecipient)
            put("author", message.author.trim().ifBlank { "Athlète" })
            put("text", message.text)
            put("timestampMs", message.timestampMs.takeIf { it > 0L } ?: System.currentTimeMillis())
            message.authorAvatarBase64?.takeIf { it.isNotBlank() }?.let { put("authorAvatarBase64", it) }
            message.attachmentName?.takeIf { it.isNotBlank() }?.let { put("attachmentName", it) }
            message.attachmentBase64?.takeIf { it.isNotBlank() }?.let { put("attachmentBase64", it) }
        }

        rootRef
            .child(threadId)
            .child("messages")
            .child(msgId)
            .setValue(payload)
            .await()
    }

    fun observePrivateMessages(
        userA: String,
        userB: String
    ): Flow<List<ChatMessage>> = callbackFlow {
        val cleanA = sanitizeKey(userA)
        val cleanB = sanitizeKey(userB)
        if (cleanA.isBlank() || cleanB.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val messagesRef = rootRef
            .child(threadIdFor(cleanA, cleanB))
            .child("messages")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    val id = child.child("id").getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }
                        ?: child.key.orEmpty()
                    if (id.isBlank()) return@mapNotNull null

                    val senderId = child.child("senderId").getValue(String::class.java).orEmpty()
                    val author = child.child("author").getValue(String::class.java)
                        ?.ifBlank { "Athlète" }
                        ?: "Athlète"
                    val text = child.child("text").getValue(String::class.java).orEmpty()
                    val timestampMs = child.child("timestampMs").getValue(Long::class.java) ?: 0L
                    val avatarB64 = child.child("authorAvatarBase64")
                        .getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }
                    val attachmentName = child.child("attachmentName")
                        .getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }
                    val attachmentBase64 = child.child("attachmentBase64")
                        .getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }

                    ChatMessage(
                        id = id,
                        senderId = senderId,
                        author = author,
                        text = text,
                        timestampMs = timestampMs,
                        authorAvatarBase64 = avatarB64,
                        attachmentName = attachmentName,
                        attachmentBase64 = attachmentBase64
                    )
                }.sortedBy { it.timestampMs }

                trySend(list)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        messagesRef.addValueEventListener(listener)
        awaitClose { messagesRef.removeEventListener(listener) }
    }
}
