package com.stefsav.muscutracker.chat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private const val MAX_PRIVATE_ATTACHMENT_BASE64_CHARS = 700_000

data class ChatMessage(
    val id: String,
    val senderId: String,
    val author: String,
    val text: String,
    val timestampMs: Long,
    val authorAvatarBase64: String? = null,
    val attachmentName: String? = null,
    val attachmentBase64: String? = null
)

interface GeneralChatRepository {
    suspend fun fetchMessages(): List<ChatMessage>
    suspend fun sendMessage(message: ChatMessage): Result<Unit>
    fun observeMessages(): Flow<List<ChatMessage>>? = null
}

private const val CHAT_PREFS_NAME = "muscu_tracker_chat_prefs"
private const val KEY_DEVICE_SENDER_ID = "chat_device_sender_id"
private const val KEY_LOCAL_CHAT_JSON = "local_general_chat_messages"

private const val CHAT_NOTIF_CHANNEL_PREFIX = "muscu_tracker_chat_channel_"
private const val KEY_LAST_NOTIFIED_CHAT_TS = "last_notified_chat_timestamp_ms"

private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

fun getOrCreateChatSenderId(context: Context): String {
    val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_DEVICE_SENDER_ID, null)
    if (!existing.isNullOrBlank()) return existing
    val created = UUID.randomUUID().toString()
    prefs.edit().putString(KEY_DEVICE_SENDER_ID, created).apply()
    return created
}

fun buildPrivateThreadId(userA: String, userB: String): String {
    val pair = listOf(userA.trim(), userB.trim()).sorted()
    return "${pair[0]}__${pair[1]}"
}

suspend fun encodeAvatarBase64FromPath(avatarPath: String?): String? {
    if (avatarPath.isNullOrBlank()) return null
    return withContext(Dispatchers.IO) {
        try {
            val file = File(avatarPath)
            if (!file.exists() || !file.isFile) return@withContext null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val targetSize = 96
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / (sampleSize * 2) >= targetSize) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return@withContext null
            val scaled = Bitmap.createScaledBitmap(decoded, targetSize, targetSize, true)
            if (scaled !== decoded) {
                decoded.recycle()
            }

            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 68, baos)
            scaled.recycle()

            val bytes = baos.toByteArray()
            if (bytes.isEmpty() || bytes.size > 90_000) return@withContext null
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }
}

private fun decodeAvatarBase64ToAndroidBitmap(base64Str: String?): Bitmap? {
    if (base64Str.isNullOrBlank()) return null
    return try {
        val bytes = Base64.decode(base64Str, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }
}

private fun createCircularAvatarBitmap(source: Bitmap): Bitmap {
    val size = minOf(source.width, source.height).coerceAtLeast(1)
    val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val destRect = RectF(0f, 0f, size.toFloat(), size.toFloat())
    val path = Path().apply { addOval(destRect, Path.Direction.CW) }
    canvas.clipPath(path)

    val left = ((source.width - size) / 2f).coerceAtLeast(0f)
    val top = ((source.height - size) / 2f).coerceAtLeast(0f)
    val srcRect = Rect(
        left.toInt(),
        top.toInt(),
        (left + size).toInt().coerceAtMost(source.width),
        (top + size).toInt().coerceAtMost(source.height)
    )
    canvas.drawBitmap(source, srcRect, destRect, paint)
    return output
}

private fun decodeAvatarBase64ToBitmap(base64Str: String?): ImageBitmap? =
    decodeAvatarBase64ToAndroidBitmap(base64Str)?.asImageBitmap()

private fun extractUrls(text: String): List<String> {
    return URL_REGEX.findAll(text)
        .map { match ->
            match.value.trimEnd('.', ',', ';', ')', ']', '!')
        }
        .filter { it.isNotBlank() }
        .distinct()
        .toList()
}

private fun openExternalUrl(context: Context, rawUrl: String) {
    try {
        val cleanUrl = rawUrl.trim()
        val uri = Uri.parse(cleanUrl)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Impossible d'ouvrir ce lien", Toast.LENGTH_SHORT).show()
    }
}

private fun buildLinkAnnotatedText(text: String, inkBlackColor: Color) =
    buildAnnotatedString {
        append(text)
        URL_REGEX.findAll(text).forEach { match ->
            val rawMatch = match.value
            val cleanUrl = rawMatch.trimEnd('.', ',', ';', ')', ']', '!')
            val endOffset = match.range.first + cleanUrl.length
            if (endOffset > match.range.first) {
                addStyle(
                    style = SpanStyle(
                        color = Color(0xFF1D4ED8),
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline
                    ),
                    start = match.range.first,
                    end = endOffset
                )
                addStringAnnotation(
                    tag = "URL",
                    annotation = cleanUrl,
                    start = match.range.first,
                    end = endOffset
                )
            }
        }
        addStyle(
            style = SpanStyle(color = inkBlackColor),
            start = 0,
            end = 0
        )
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
                    val avatarRaw = obj.optString("authorAvatarBase64", "")
                    val attNameRaw = obj.optString("attachmentName", "")
                    val attB64Raw = obj.optString("attachmentBase64", "")
                    add(
                        ChatMessage(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            senderId = obj.optString("senderId", ""),
                            author = obj.optString("author", "Athlète"),
                            text = obj.optString("text", ""),
                            timestampMs = obj.optLong("timestampMs", 0L),
                            authorAvatarBase64 = avatarRaw.ifBlank { null },
                            attachmentName = attNameRaw.ifBlank { null },
                            attachmentBase64 = attB64Raw.ifBlank { null }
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
                        if (!m.authorAvatarBase64.isNullOrBlank()) {
                            put("authorAvatarBase64", m.authorAvatarBase64)
                        }
                        if (!m.attachmentName.isNullOrBlank()) {
                            put("attachmentName", m.attachmentName)
                        }
                        if (!m.attachmentBase64.isNullOrBlank()) {
                            put("attachmentBase64", m.attachmentBase64)
                        }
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
            val cleanText = message.text.trim().take(600)
            if (cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message vide"))
            }
            val payload = mutableMapOf<String, Any>(
                "id" to message.id,
                "senderId" to message.senderId,
                "author" to message.author.trim().ifBlank { "Athlète" }.take(28),
                "text" to cleanText,
                "timestampMs" to message.timestampMs
            )
            if (!message.authorAvatarBase64.isNullOrBlank()) {
                payload["authorAvatarBase64"] = message.authorAvatarBase64
            }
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
            val avatarB64 = child.child("authorAvatarBase64").getValue(String::class.java)
                ?.takeIf { it.isNotBlank() }
            if (text.isNotBlank()) {
                list.add(
                    ChatMessage(
                        id = id,
                        senderId = senderId,
                        author = author,
                        text = text,
                        timestampMs = ts,
                        authorAvatarBase64 = avatarB64
                    )
                )
            }
        }
        return list.sortedBy { it.timestampMs }
    }
}

class FirebasePrivateChatRepository(
    private val databaseUrl: String = "https://muscu-tracker-4ba18-default-rtdb.europe-west1.firebasedatabase.app"
) {
    private val rootRef = FirebaseDatabase.getInstance(databaseUrl).getReference("private_chats")

    suspend fun sendPrivateMessage(
        mySenderId: String,
        recipientSenderId: String,
        message: ChatMessage
    ): Result<Unit> {
        return try {
            if (recipientSenderId.isBlank()) {
                return Result.failure(IllegalArgumentException("Destinataire privé non défini"))
            }
            val cleanText = message.text.trim().take(1200)
            if (cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message vide"))
            }
            val threadId = buildPrivateThreadId(mySenderId, recipientSenderId)
            val payload = mutableMapOf<String, Any>(
                "id" to message.id,
                "senderId" to mySenderId,
                "recipientId" to recipientSenderId,
                "author" to message.author.trim().ifBlank { "Athlète" }.take(28),
                "text" to cleanText,
                "timestampMs" to message.timestampMs
            )
            if (!message.authorAvatarBase64.isNullOrBlank()) {
                payload["authorAvatarBase64"] = message.authorAvatarBase64
            }
            val attachmentB64 = message.attachmentBase64?.takeIf {
                it.isNotBlank() && it.length <= MAX_PRIVATE_ATTACHMENT_BASE64_CHARS
            }
            val attachmentName = message.attachmentName?.trim()?.take(80)?.takeIf { it.isNotBlank() }
            if (attachmentB64 != null) {
                payload["attachmentBase64"] = attachmentB64
                payload["attachmentName"] = attachmentName ?: "workout_${message.id}.fit"
            }
            rootRef.child(threadId).child("messages").child(message.id).setValue(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observePrivateMessages(
        mySenderId: String,
        recipientSenderId: String
    ): Flow<List<ChatMessage>> = callbackFlow {
        val threadId = buildPrivateThreadId(mySenderId, recipientSenderId)
        val query = rootRef.child(threadId).child("messages").orderByChild("timestampMs").limitToLast(100)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = mutableListOf<ChatMessage>()
                for (child in snapshot.children) {
                    val id = child.child("id").getValue(String::class.java) ?: child.key ?: continue
                    val senderId = child.child("senderId").getValue(String::class.java).orEmpty()
                    val author = child.child("author").getValue(String::class.java)
                        .orEmpty()
                        .ifBlank { "Athlète" }
                    val text = child.child("text").getValue(String::class.java).orEmpty()
                    val ts = child.child("timestampMs").getValue(Long::class.java) ?: 0L
                    val avatarB64 = child.child("authorAvatarBase64").getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }
                    val attName = child.child("attachmentName").getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }
                    val attB64 = child.child("attachmentBase64").getValue(String::class.java)
                        ?.takeIf { it.isNotBlank() }
                    if (text.isNotBlank() || attB64 != null) {
                        list.add(
                            ChatMessage(
                                id = id,
                                senderId = senderId,
                                author = author,
                                text = text,
                                timestampMs = ts,
                                authorAvatarBase64 = avatarB64,
                                attachmentName = attName,
                                attachmentBase64 = attB64
                            )
                        )
                    }
                }
                trySend(list.sortedBy { it.timestampMs })
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }
}

private fun formatChatTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return Instant.ofEpochMilli(timestampMs)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE))
}

@Composable
private fun ChatAuthorAvatar(
    author: String,
    avatarBase64: String?,
    inkBlackColor: Color,
    accentSurfaceColor: Color,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(avatarBase64) {
        decodeAvatarBase64ToBitmap(avatarBase64)
    }
    val initial = remember(author) {
        author.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }

    Surface(
        modifier = modifier.size(30.dp),
        shape = CircleShape,
        color = accentSurfaceColor,
        border = BorderStroke(1.5.dp, inkBlackColor)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Avatar de $author",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(accentSurfaceColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    color = inkBlackColor
                )
            }
        }
    }
}

fun notifyIncomingChatMessage(
    context: Context,
    message: ChatMessage,
    mySenderId: String,
    mainActivityClass: Class<*>,
    themeColorInt: Int = 0xFFA81D17.toInt(),
    isBlueTheme: Boolean = false
) {
    if (message.senderId == mySenderId || message.text.isBlank()) return

    try {
        val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        val lastNotifiedTs = prefs.getLong(KEY_LAST_NOTIFIED_CHAT_TS, 0L)
        if (message.timestampMs <= lastNotifiedTs) return

        val themeSuffix = if (isBlueTheme) "blue" else "crimson"
        val channelId = "$CHAT_NOTIF_CHANNEL_PREFIX$themeSuffix"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                channelId,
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

        val senderPhotoBitmap = decodeAvatarBase64ToAndroidBitmap(message.authorAvatarBase64)
            ?.let { createCircularAvatarBitmap(it) }
        val authorLabel = message.author.ifBlank { "Athlète" }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Tchat • $authorLabel")
            .setContentText(message.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.text))
            .setColor(themeColorInt)
            .setColorized(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (senderPhotoBitmap != null) {
            builder.setLargeIcon(senderPhotoBitmap)
        }

        NotificationManagerCompat.from(context).notify(message.id.hashCode(), builder.build())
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
    repository: GeneralChatRepository? = null,
    authorAvatarPath: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo: GeneralChatRepository = remember(context, repository) {
        repository ?: LocalGeneralChatRepository(context)
    }
    val senderId = remember(context) { getOrCreateChatSenderId(context) }

    var encodedAvatarBase64 by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(authorAvatarPath) {
        encodedAvatarBase64 = encodeAvatarBase64FromPath(authorAvatarPath)
    }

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
                        val displayAuthor = msg.author.ifBlank { "Athlète" }
                        val effectiveAvatarB64 = msg.authorAvatarBase64
                            ?: if (isMine) encodedAvatarBase64 else null
                        val detectedUrls = remember(msg.text) { extractUrls(msg.text) }
                        val annotatedMsg = remember(msg.text, inkBlackColor) {
                            buildLinkAnnotatedText(msg.text, inkBlackColor)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            if (!isMine) {
                                ChatAuthorAvatar(
                                    author = displayAuthor,
                                    avatarBase64 = effectiveAvatarB64,
                                    inkBlackColor = inkBlackColor,
                                    accentSurfaceColor = creamSurfaceColor,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isMine) goldPillColor else creamSurfaceColor,
                                border = BorderStroke(1.5.dp, inkBlackColor),
                                modifier = Modifier.widthIn(max = 280.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = displayAuthor,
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

                                    @Suppress("DEPRECATION")
                                    ClickableText(
                                        text = annotatedMsg,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            color = inkBlackColor
                                        ),
                                        onClick = { offset ->
                                            val hit = annotatedMsg.getStringAnnotations("URL", offset, offset)
                                                .firstOrNull()
                                            if (hit != null) {
                                                openExternalUrl(context, hit.item)
                                            } else if (detectedUrls.size == 1) {
                                                openExternalUrl(context, detectedUrls.first())
                                            }
                                        }
                                    )

                                    detectedUrls.forEach { url ->
                                        val isApkLink = url.contains(".apk", ignoreCase = true) ||
                                            url.contains("drive.google.com", ignoreCase = true)
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (isMine) creamSurfaceColor else goldPillColor,
                                            border = BorderStroke(1.5.dp, inkBlackColor),
                                            onClick = { openExternalUrl(context, url) }
                                        ) {
                                            Text(
                                                text = if (isApkLink) "Ouvrir / Télécharger la version" else "Ouvrir le lien",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Black,
                                                color = inkBlackColor,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (isMine) {
                                ChatAuthorAvatar(
                                    author = displayAuthor,
                                    avatarBase64 = effectiveAvatarB64,
                                    inkBlackColor = inkBlackColor,
                                    accentSurfaceColor = goldPillColor,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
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
                    onValueChange = { draftText = it.take(600) },
                    placeholder = { Text("Écrire un message ou coller un lien...") },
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
                            timestampMs = System.currentTimeMillis(),
                            authorAvatarBase64 = encodedAvatarBase64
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
