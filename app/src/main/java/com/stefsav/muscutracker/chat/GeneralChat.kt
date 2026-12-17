package com.stefsav.muscutracker.chat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class ChatMessage(
    val id: String,
    val senderId: String,
    val author: String,
    val text: String,
    val timestampMs: Long
)

interface GeneralChatRepository {
    suspend fun fetchMessages(): List<ChatMessage>
    suspend fun sendMessage(message: ChatMessage): Result<Unit>
    fun observeMessages(): Flow<List<ChatMessage>>? = null
}

private const val CHAT_PREFS_NAME = "muscu_tracker_chat_prefs"
private const val KEY_DEVICE_SENDER_ID = "chat_device_sender_id"
private const val KEY_LOCAL_CHAT_JSON = "local_general_chat_messages"

private const val CHAT_NOTIF_CHANNEL_ID = "muscu_tracker_chat_channel"
private const val KEY_LAST_NOTIFIED_CHAT_TS = "last_notified_chat_timestamp_ms"

fun getOrCreateChatSenderId(context: Context): String {
    val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_DEVICE_SENDER_ID, null)
    if (!existing.isNullOrBlank()) return existing
    val created = UUID.randomUUID().toString()
    prefs.edit().putString(KEY_DEVICE_SENDER_ID, created).apply()
    return created
}

class LocalGeneralChatRepository(private val context: Context) : GeneralChatRepository {
    override suspend fun fetchMessages(): List<ChatMessage> {
        val raw = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOCAL_CHAT_JSON, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ChatMessage(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            senderId = obj.optString("senderId", ""),
                            author = obj.optString("author", "Athlète"),
                            text = obj.optString("text", ""),
                            timestampMs = obj.optLong("timestampMs", 0L)
                        )
                    )
                }
            }.sortedBy { it.timestampMs }
        } catch (e: Exception) {
            throw IllegalStateException("Erreur de lecture du tchat local", e)
        }
    }

    override suspend fun sendMessage(message: ChatMessage): Result<Unit> {
        return try {
            val current = fetchMessages().toMutableList()
            current.add(message)
            val trimmed = current.takeLast(100)
            val arr = JSONArray()
            trimmed.forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("senderId", m.senderId)
                        put("author", m.author)
                        put("text", m.text)
                        put("timestampMs", m.timestampMs)
                    }
                )
            }
            context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LOCAL_CHAT_JSON, arr.toString())
                .apply()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

class FirebaseGeneralChatRepository(
    private val roomPath: String = "general_chat_messages",
    private val databaseUrl: String = "https://muscu-tracker-4ba18-default-rtdb.europe-west1.firebasedatabase.app"
) : GeneralChatRepository {

    private val dbRef = FirebaseDatabase.getInstance(databaseUrl).getReference(roomPath)

    override suspend fun fetchMessages(): List<ChatMessage> {
        val snapshot = dbRef.orderByChild("timestampMs").limitToLast(100).get().await()
        return parseMessagesSnapshot(snapshot)
    }

    override suspend fun sendMessage(message: ChatMessage): Result<Unit> {
        return try {
            val cleanText = message.text.trim().take(400)
            if (cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message vide"))
            }
            val payload = mapOf(
                "id" to message.id,
                "senderId" to message.senderId,
                "author" to message.author.trim().ifBlank { "Athlète" }.take(28),
                "text" to cleanText,
                "timestampMs" to message.timestampMs
            )
            dbRef.child(message.id).setValue(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observeMessages(): Flow<List<ChatMessage>> = callbackFlow {
        val query = dbRef.orderByChild("timestampMs").limitToLast(100)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    trySend(parseMessagesSnapshot(snapshot))
                } catch (e: Exception) {
                    close(e)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }

    private fun parseMessagesSnapshot(snapshot: DataSnapshot): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        for (child in snapshot.children) {
            val id = child.child("id").getValue(String::class.java) ?: child.key ?: continue
            val senderId = child.child("senderId").getValue(String::class.java).orEmpty()
            val author = child.child("author").getValue(String::class.java)
                .orEmpty()
                .ifBlank { "Athlète" }
            val text = child.child("text").getValue(String::class.java).orEmpty()
            val ts = child.child("timestampMs").getValue(Long::class.java) ?: 0L
            if (text.isNotBlank()) {
                list.add(
                    ChatMessage(
                        id = id,
                        senderId = senderId,
                        author = author,
                        text = text,
                        timestampMs = ts
                    )
                )
            }
        }
        return list.sortedBy { it.timestampMs }
    }
}

private fun formatChatTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return Instant.ofEpochMilli(timestampMs)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE))
}

fun notifyIncomingChatMessage(
    context: Context,
    message: ChatMessage,
    mySenderId: String,
    mainActivityClass: Class<*>
) {
    if (message.senderId == mySenderId || message.text.isBlank()) return

    try {
        val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        val lastNotifiedTs = prefs.getLong(KEY_LAST_NOTIFIED_CHAT_TS, 0L)
        if (message.timestampMs <= lastNotifiedTs) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHAT_NOTIF_CHANNEL_ID,
                "Messages Tchat général",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications lors de la réception d'un message dans le tchat"
            }
            nm.createNotificationChannel(channel)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(context, mainActivityClass).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_screen", "chat")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            message.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val authorLabel = message.author.ifBlank { "Athlète" }
        val notif = NotificationCompat.Builder(context, CHAT_NOTIF_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Tchat • $authorLabel")
            .setContentText(message.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(message.id.hashCode(), notif)
        prefs.edit().putLong(KEY_LAST_NOTIFIED_CHAT_TS, message.timestampMs).apply()
    } catch (_: Exception) {
    }
}

@Composable
fun GeneralChatScreen(
    defaultAuthorName: String,
    cardSurfaceColor: Color,
    creamSurfaceColor: Color,
    goldPillColor: Color,
    inkBlackColor: Color,
    whiteTextColor: Color,
    onBackToWorkout: () -> Unit,
    repository: GeneralChatRepository? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo: GeneralChatRepository = remember(context, repository) {
        repository ?: LocalGeneralChatRepository(context)
    }
    val senderId = remember(context) { getOrCreateChatSenderId(context) }

    var authorName by remember {
        mutableStateOf(defaultAuthorName.trim().ifBlank { "Athlète" })
    }

    LaunchedEffect(defaultAuthorName) {
        val cleanProfileName = defaultAuthorName.trim()
        if (cleanProfileName.isNotBlank()) {
            authorName = cleanProfileName
        } else if (authorName.isBlank()) {
            authorName = "Athlète"
        }
    }

    var draftText by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    suspend fun loadMessagesNow() {
        isLoading = true
        try {
            val fetched = repo.fetchMessages()
            messages = fetched
            errorBanner = null
            if (fetched.isNotEmpty()) {
                listState.animateScrollToItem(fetched.lastIndex)
            }
        } catch (e: Exception) {
            errorBanner = "Erreur de chargement Firebase : ${e.message ?: "réseau indisponible"}"
        } finally {
            isLoading = false
        }
    }

    fun reloadMessages() {
        scope.launch {
            loadMessagesNow()
        }
    }

    LaunchedEffect(repo) {
        val liveFlow = repo.observeMessages()
        if (liveFlow != null) {
            isLoading = true
            try {
                liveFlow.collectLatest { updated ->
                    isLoading = false
                    val hadNewMessage = updated.size > messages.size ||
                        updated.lastOrNull()?.id != messages.lastOrNull()?.id
                    messages = updated
                    errorBanner = null
                    if (hadNewMessage && updated.isNotEmpty()) {
                        listState.animateScrollToItem(updated.lastIndex)
                    }
                }
            } catch (e: Exception) {
                isLoading = false
                errorBanner = "Connexion temps réel Firebase interrompue : ${e.message ?: "réseau indisponible"}"
                loadMessagesNow()
            }
        } else {
            loadMessagesNow()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tchat général",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = whiteTextColor
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = creamSurfaceColor,
                    border = BorderStroke(1.5.dp, inkBlackColor),
                    onClick = { reloadMessages() }
                ) {
                    Text(
                        text = if (isLoading) "..." else "Actualiser",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = inkBlackColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = creamSurfaceColor,
                    border = BorderStroke(1.5.dp, inkBlackColor),
                    onClick = onBackToWorkout
                ) {
                    Text(
                        text = "Séance",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = inkBlackColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = creamSurfaceColor
        ) {
            OutlinedTextField(
                value = authorName,
                onValueChange = { authorName = it.take(28) },
                label = { Text("Ton pseudo") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        if (errorBanner != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFDC2626),
                border = BorderStroke(1.5.dp, inkBlackColor)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = whiteTextColor,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = creamSurfaceColor,
                        onClick = { reloadMessages() }
                    ) {
                        Text(
                            text = "Réessayer",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Black,
                            color = inkBlackColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(18.dp),
            color = cardSurfaceColor
        ) {
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val emptyText = when {
                        isLoading -> "Chargement des messages..."
                        errorBanner != null -> "Impossible de charger les messages pour le moment."
                        else -> "Aucun message dans le salon général pour l'instant."
                    }
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = creamSurfaceColor,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isMine = msg.senderId == senderId
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isMine) goldPillColor else creamSurfaceColor,
                                border = BorderStroke(1.5.dp, inkBlackColor),
                                modifier = Modifier.widthIn(max = 310.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = msg.author.ifBlank { "Athlète" },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Black,
                                            color = inkBlackColor
                                        )
                                        Text(
                                            text = formatChatTime(msg.timestampMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = inkBlackColor.copy(alpha = 0.7f)
                                        )
                                    }
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = inkBlackColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = creamSurfaceColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it.take(400) },
                    placeholder = { Text("Écrire un message...") },
                    maxLines = 3,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (draftText.isNotBlank() && !isSending) Color(0xFF16A34A) else Color(0xFF9C9A96),
                    border = BorderStroke(2.dp, inkBlackColor),
                    enabled = draftText.isNotBlank() && !isSending,
                    onClick = {
                        val cleanBody = draftText.trim()
                        if (cleanBody.isEmpty()) return@Surface
                        val cleanAuthor = authorName.trim().ifBlank { "Athlète" }
                        isSending = true
                        errorBanner = null
                        val newMsg = ChatMessage(
                            id = UUID.randomUUID().toString(),
                            senderId = senderId,
                            author = cleanAuthor,
                            text = cleanBody,
                            timestampMs = System.currentTimeMillis()
                        )
                        scope.launch {
                            val result = repo.sendMessage(newMsg)
                            isSending = false
                            if (result.isSuccess) {
                                draftText = ""
                                if (repo.observeMessages() == null) {
                                    loadMessagesNow()
                                }
                            } else {
                                errorBanner = "Envoi impossible : ${result.exceptionOrNull()?.message ?: "erreur"}"
                            }
                        }
                    }
                ) {
                    Text(
                        text = if (isSending) "..." else "Envoyer",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = whiteTextColor,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}
