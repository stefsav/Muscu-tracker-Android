package com.stefsav.muscutracker.chat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.stefsav.muscutracker.MainActivity
import com.stefsav.muscutracker.R
import java.util.concurrent.atomic.AtomicInteger

private const val FIREBASE_DB_URL = "https://muscu-tracker-4ba18-default-rtdb.europe-west1.firebasedatabase.app"
private fun dbInstance(): FirebaseDatabase = FirebaseDatabase.getInstance(FIREBASE_DB_URL)
private const val FCM_TOKENS_NODE = "fcm_tokens"
private const val PRESENCE_NODE = "presence"
private const val CHAT_CHANNEL_ID = "muscu_tracker_chat_channel"
private const val PRIVATE_CHAT_CHANNEL_ID = "muscu_tracker_private_chat_channel"
private const val CHAT_PREFS_NAME = "muscu_tracker_chat_prefs"
private const val KEY_LAST_NOTIFIED_TS = "last_notified_chat_timestamp_ms"
private const val KEY_LAST_NOTIFIED_PRIVATE_TS = "last_notified_private_chat_timestamp_ms"
private const val KEY_THEME_COLOR = "theme_color_int"
private const val KEY_IS_BLUE_THEME = "is_blue_theme"

private const val KEY_WIDGET_SENDER_ID = "widget_last_sender_id"
private const val KEY_WIDGET_AUTHOR = "widget_last_author"
private const val KEY_WIDGET_BODY = "widget_last_body"
private const val KEY_WIDGET_IS_PRIVATE = "widget_last_is_private"
private const val KEY_WIDGET_TS = "widget_last_ts"

const val ACTION_MUSCU_WIDGET_UPDATE = "com.stefsav.muscutracker.action.WIDGET_UPDATE"

private val foregroundNotifSeq = AtomicInteger(2000)

data class OnlineUser(
    val senderId: String,
    val author: String,
    val online: Boolean,
    val lastSeen: Long,
    val avatarBase64: String? = null
)

data class WidgetChatSnapshot(
    val senderId: String,
    val author: String,
    val body: String,
    val isPrivate: Boolean,
    val timestampMs: Long,
    val avatarBitmap: Bitmap?,
    val themeColorInt: Int,
    val isBlueTheme: Boolean
)

fun saveNotificationThemePrefs(context: Context, themeColorInt: Int, isBlueTheme: Boolean) {
    context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt(KEY_THEME_COLOR, themeColorInt)
        .putBoolean(KEY_IS_BLUE_THEME, isBlueTheme)
        .apply()
}

private fun avatarPrefKey(senderId: String) = "avatar_b64_$senderId"

fun cacheSenderAvatar(context: Context, senderId: String, avatarBase64: String?) {
    if (senderId.isBlank() || avatarBase64.isNullOrBlank()) return
    context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(avatarPrefKey(senderId), avatarBase64)
        .apply()
}

private fun loadSenderAvatarBitmap(context: Context, senderId: String): Bitmap? {
    if (senderId.isBlank()) return null
    val raw = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(avatarPrefKey(senderId), null)
        ?: return null
    return try {
        val clean = raw.substringAfter("base64,", raw)
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }
}

fun saveWidgetChatSnapshot(
    context: Context,
    senderId: String,
    author: String,
    body: String,
    isPrivate: Boolean,
    timestampMs: Long = System.currentTimeMillis()
) {
    context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_WIDGET_SENDER_ID, senderId)
        .putString(KEY_WIDGET_AUTHOR, author.ifBlank { "Membre" })
        .putString(KEY_WIDGET_BODY, body)
        .putBoolean(KEY_WIDGET_IS_PRIVATE, isPrivate)
        .putLong(KEY_WIDGET_TS, timestampMs)
        .apply()
    refreshMuscuTrackerWidgets(context)
}

fun loadWidgetChatSnapshot(context: Context): WidgetChatSnapshot {
    val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
    val senderId = prefs.getString(KEY_WIDGET_SENDER_ID, "").orEmpty()
    return WidgetChatSnapshot(
        senderId = senderId,
        author = prefs.getString(KEY_WIDGET_AUTHOR, "Membre").orEmpty().ifBlank { "Membre" },
        body = prefs.getString(KEY_WIDGET_BODY, "Aucun message récent").orEmpty(),
        isPrivate = prefs.getBoolean(KEY_WIDGET_IS_PRIVATE, false),
        timestampMs = prefs.getLong(KEY_WIDGET_TS, 0L),
        avatarBitmap = loadSenderAvatarBitmap(context, senderId),
        themeColorInt = prefs.getInt(KEY_THEME_COLOR, 0),
        isBlueTheme = prefs.getBoolean(KEY_IS_BLUE_THEME, false)
    )
}

fun refreshMuscuTrackerWidgets(context: Context, widgetProviderClass: Class<*>? = null) {
    try {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        if (widgetProviderClass != null) {
            val ids = mgr.getAppWidgetIds(ComponentName(appContext, widgetProviderClass))
            if (ids.isNotEmpty()) {
                val intent = Intent(appContext, widgetProviderClass).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                appContext.sendBroadcast(intent)
            }
        } else {
            val intent = Intent(ACTION_MUSCU_WIDGET_UPDATE).setPackage(appContext.packageName)
            appContext.sendBroadcast(intent)
        }
    } catch (_: Exception) {
    }
}

private fun ensureChatNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHAT_CHANNEL_ID,
            "Messages Tchat général",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications lors de la réception d'un message dans le tchat"
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)
    }
}

private fun ensurePrivateChatNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            PRIVATE_CHAT_CHANNEL_ID,
            "Messages Tchat privé",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications lors de la réception d'un message privé ou d'un fichier .FIT"
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)
    }
}

private fun extractStringProp(obj: Any, names: List<String>): String {
    for (prop in names) {
        try {
            val getter = "get" + prop.replaceFirstChar { it.uppercaseChar() }
            val v = try {
                obj.javaClass.getMethod(getter).invoke(obj)
            } catch (_: NoSuchMethodException) {
                obj.javaClass.getField(prop).get(obj)
            } as? String
            if (!v.isNullOrBlank()) return v.trim()
        } catch (_: Exception) {
        }
    }
    return ""
}

private fun extractLongProp(obj: Any, names: List<String>): Long {
    for (prop in names) {
        try {
            val getter = "get" + prop.replaceFirstChar { it.uppercaseChar() }
            val v = try {
                obj.javaClass.getMethod(getter).invoke(obj)
            } catch (_: NoSuchMethodException) {
                obj.javaClass.getField(prop).get(obj)
            }
            when (v) {
                is Long -> if (v > 0L) return v
                is Int -> if (v > 0) return v.toLong()
            }
        } catch (_: Exception) {
        }
    }
    return 0L
}

fun notifyIncomingChatMessage(
    context: Context,
    message: Any,
    mySenderId: String,
    mainActivityClass: Class<*>,
    themeColorInt: Int,
    isBlueTheme: Boolean
) {
    try {
        val senderId = extractStringProp(message, listOf("senderId", "authorId", "userId"))
        if (senderId.isNotBlank() && senderId == mySenderId) return

        val text = extractStringProp(message, listOf("text", "body", "message"))
        if (text.isBlank()) return

        val ts = extractLongProp(message, listOf("timestampMs", "timestamp", "createdAt"))
        val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        val lastTs = prefs.getLong(KEY_LAST_NOTIFIED_TS, 0L)
        if (ts > 0L && ts <= lastTs) return

        val author = extractStringProp(
            message,
            listOf("authorName", "author", "senderName", "sender", "userName", "pseudo", "name")
        ).ifBlank { "Membre" }

        saveNotificationThemePrefs(context, themeColorInt, isBlueTheme)
        saveWidgetChatSnapshot(
            context = context,
            senderId = senderId,
            author = author,
            body = text,
            isPrivate = false,
            timestampMs = if (ts > 0L) ts else System.currentTimeMillis()
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChatNotificationChannel(context)

        val notifId = if (ts > 0L) {
            (ts % 1_000_000_000L).toInt()
        } else {
            foregroundNotifSeq.incrementAndGet()
        }

        val openIntent = Intent(context, mainActivityClass).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_screen", "chat")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val avatarBitmap = loadSenderAvatarBitmap(context, senderId)

        val builder = NotificationCompat.Builder(context, CHAT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_muscle)
            .setContentTitle("Tchat • $author")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setColor(themeColorInt)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (avatarBitmap != null) {
            builder.setLargeIcon(avatarBitmap)
        }
        if (isBlueTheme) {
            builder.setSubText("Thème bleu")
        }

        NotificationManagerCompat.from(context).notify(notifId, builder.build())

        if (ts > 0L) {
            prefs.edit().putLong(KEY_LAST_NOTIFIED_TS, ts).apply()
        }
    } catch (_: Exception) {
    }
}

fun notifyIncomingPrivateChatMessage(
    context: Context,
    message: Any,
    mySenderId: String,
    mainActivityClass: Class<*>,
    themeColorInt: Int,
    isBlueTheme: Boolean
) {
    try {
        val senderId = extractStringProp(message, listOf("senderId", "authorId", "userId"))
        if (senderId.isNotBlank() && senderId == mySenderId) return

        val text = extractStringProp(message, listOf("text", "body", "message"))
        val attachmentName = extractStringProp(message, listOf("attachmentName"))
        val body = when {
            text.isNotBlank() && attachmentName.isNotBlank() -> "$text • $attachmentName"
            text.isNotBlank() -> text
            attachmentName.isNotBlank() -> "Fichier .FIT reçu : $attachmentName"
            else -> return
        }

        val ts = extractLongProp(message, listOf("timestampMs", "timestamp", "createdAt"))
        val prefs = context.getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        val lastTs = prefs.getLong(KEY_LAST_NOTIFIED_PRIVATE_TS, 0L)
        if (ts > 0L && ts <= lastTs) return

        val author = extractStringProp(
            message,
            listOf("authorName", "author", "senderName", "sender", "userName", "pseudo", "name")
        ).ifBlank { "Membre" }

        saveNotificationThemePrefs(context, themeColorInt, isBlueTheme)
        saveWidgetChatSnapshot(
            context = context,
            senderId = senderId,
            author = author,
            body = body,
            isPrivate = true,
            timestampMs = if (ts > 0L) ts else System.currentTimeMillis()
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensurePrivateChatNotificationChannel(context)

        val notifId = if (ts > 0L) {
            ((ts % 1_000_000_000L).toInt() + 500_000_000)
        } else {
            foregroundNotifSeq.incrementAndGet()
        }

        val openIntent = Intent(context, mainActivityClass).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_screen", "private_chat")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val avatarBitmap = loadSenderAvatarBitmap(context, senderId)

        val builder = NotificationCompat.Builder(context, PRIVATE_CHAT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_muscle)
            .setContentTitle("MP • $author")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setColor(themeColorInt)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (avatarBitmap != null) {
            builder.setLargeIcon(avatarBitmap)
        }
        if (isBlueTheme) {
            builder.setSubText("Thème bleu")
        }

        NotificationManagerCompat.from(context).notify(notifId, builder.build())

        if (ts > 0L) {
            prefs.edit().putLong(KEY_LAST_NOTIFIED_PRIVATE_TS, ts).apply()
        }
    } catch (_: Exception) {
    }
}

fun registerCurrentFcmToken(context: Context) {
    val senderId = getOrCreateChatSenderId(context)
    FirebaseMessaging.getInstance().token
        .addOnSuccessListener { token ->
            if (!token.isNullOrBlank()) {
                saveFcmTokenToDatabase(senderId, token)
            }
        }
}

private fun saveFcmTokenToDatabase(senderId: String, token: String) {
    try {
        val payload = mapOf(
            "token" to token,
            "updatedAt" to ServerValue.TIMESTAMP
        )
        dbInstance()
            .getReference(FCM_TOKENS_NODE)
            .child(senderId)
            .setValue(payload)
    } catch (_: Exception) {
    }
}

fun registerUserPresence(
    context: Context,
    author: String,
    avatarBase64: String? = null
) {
    try {
        val senderId = getOrCreateChatSenderId(context)
        val cleanAuthor = author.trim().ifBlank { "Membre" }.take(28)
        val userRef = dbInstance()
            .getReference(PRESENCE_NODE)
            .child(senderId)

        val onlinePayload = mutableMapOf<String, Any>(
            "author" to cleanAuthor,
            "online" to true,
            "lastSeen" to ServerValue.TIMESTAMP
        )
        val offlinePayload = mutableMapOf<String, Any>(
            "author" to cleanAuthor,
            "online" to false,
            "lastSeen" to ServerValue.TIMESTAMP
        )

        if (!avatarBase64.isNullOrBlank()) {
            onlinePayload["avatarBase64"] = avatarBase64
            offlinePayload["avatarBase64"] = avatarBase64
            cacheSenderAvatar(context, senderId, avatarBase64)
        }

        userRef.onDisconnect().setValue(offlinePayload)
        userRef.setValue(onlinePayload)
    } catch (_: Exception) {
    }
}

fun clearUserPresence(context: Context, author: String = "Membre") {
    try {
        val senderId = getOrCreateChatSenderId(context)
        val cleanAuthor = author.trim().ifBlank { "Membre" }.take(28)
        val userRef = dbInstance()
            .getReference(PRESENCE_NODE)
            .child(senderId)

        val offlinePayload = mapOf(
            "author" to cleanAuthor,
            "online" to false,
            "lastSeen" to ServerValue.TIMESTAMP
        )

        userRef.onDisconnect().cancel()
        userRef.setValue(offlinePayload)
    } catch (_: Exception) {
    }
}

fun observeOnlineUsers(
    maxInactiveMillis: Long = 5 * 60 * 1000L,
    cacheContext: Context? = null,
    onUsersChanged: (List<OnlineUser>) -> Unit
): ValueEventListener {
    val ref = dbInstance().getReference(PRESENCE_NODE)
    val listener = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            val now = System.currentTimeMillis()
            val list = mutableListOf<OnlineUser>()

            for (child in snapshot.children) {
                val id = child.key.orEmpty()
                if (id.isBlank()) continue

                val author = child.child("author").getValue(String::class.java)
                    ?.trim()
                    ?.ifBlank { "Membre" }
                    ?: "Membre"
                val onlineFlag = child.child("online").getValue(Boolean::class.java) ?: false
                val lastSeen = child.child("lastSeen").getValue(Long::class.java) ?: 0L
                val avatarB64 = child.child("avatarBase64").getValue(String::class.java)
                    ?.takeIf { it.isNotBlank() }

                if (cacheContext != null && avatarB64 != null) {
                    cacheSenderAvatar(cacheContext, id, avatarB64)
                }

                val isActuallyOnline = onlineFlag && (lastSeen == 0L || (now - lastSeen) <= maxInactiveMillis)
                if (isActuallyOnline) {
                    list.add(
                        OnlineUser(
                            senderId = id,
                            author = author,
                            online = true,
                            lastSeen = lastSeen,
                            avatarBase64 = avatarB64
                        )
                    )
                }
            }

            onUsersChanged(list.sortedBy { it.author.lowercase() })
        }

        override fun onCancelled(error: DatabaseError) {
        }
    }

    ref.addValueEventListener(listener)
    return listener
}

fun removeOnlineUsersListener(listener: ValueEventListener) {
    dbInstance().getReference(PRESENCE_NODE).removeEventListener(listener)
}

class ChatFirebaseMessagingService : FirebaseMessagingService() {

    private val notifSeq = AtomicInteger(1000)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isNotBlank()) {
            saveFcmTokenToDatabase(getOrCreateChatSenderId(this), token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val mySenderId = getOrCreateChatSenderId(this)
        val senderId = data["senderId"].orEmpty()

        if (senderId.isNotBlank() && senderId == mySenderId) return

        val isPrivate = data["chat_type"] == "private" || data["open_screen"] == "private_chat"
        val openScreen = if (isPrivate) "private_chat" else "chat"
        val channelId = if (isPrivate) PRIVATE_CHAT_CHANNEL_ID else CHAT_CHANNEL_ID
        val prefix = if (isPrivate) "MP" else "Tchat"

        val ts = data["timestampMs"]?.toLongOrNull() ?: 0L
        val prefs = getSharedPreferences(CHAT_PREFS_NAME, Context.MODE_PRIVATE)
        val lastTsKey = if (isPrivate) KEY_LAST_NOTIFIED_PRIVATE_TS else KEY_LAST_NOTIFIED_TS
        val lastTs = prefs.getLong(lastTsKey, 0L)
        if (ts > 0L && ts <= lastTs) return

        val authorRaw = data["author"]?.takeIf { it.isNotBlank() }.orEmpty()
        val title = authorRaw.takeIf { it.isNotBlank() }
            ?.let { "$prefix • $it" }
            ?: remoteMessage.notification?.title
            ?: if (isPrivate) "Tchat privé" else "Tchat général"

        val attachmentName = data["attachmentName"].orEmpty()
        val rawBody = data["text"]?.takeIf { it.isNotBlank() }
            ?: remoteMessage.notification?.body
        val body = when {
            !rawBody.isNullOrBlank() && attachmentName.isNotBlank() -> "$rawBody • $attachmentName"
            !rawBody.isNullOrBlank() -> rawBody
            attachmentName.isNotBlank() -> "Fichier .FIT reçu : $attachmentName"
            else -> return
        }

        val themeColorInt = prefs.getInt(KEY_THEME_COLOR, 0)
        val isBlueTheme = prefs.getBoolean(KEY_IS_BLUE_THEME, false)

        saveWidgetChatSnapshot(
            context = this,
            senderId = senderId,
            author = authorRaw.ifBlank { "Membre" },
            body = body,
            isPrivate = isPrivate,
            timestampMs = if (ts > 0L) ts else System.currentTimeMillis()
        )

        val notifId = if (ts > 0L) {
            (ts % 1_000_000_000L).toInt() + if (isPrivate) 500_000_000 else 0
        } else {
            notifSeq.incrementAndGet()
        }

        showPushNotification(
            context = this,
            senderId = senderId,
            title = title,
            body = body,
            notificationId = notifId,
            channelId = channelId,
            openScreen = openScreen,
            themeColorInt = themeColorInt,
            isBlueTheme = isBlueTheme
        )

        if (ts > 0L) {
            prefs.edit().putLong(lastTsKey, ts).apply()
        }
    }

    private fun showPushNotification(
        context: Context,
        senderId: String,
        title: String,
        body: String,
        notificationId: Int,
        channelId: String = CHAT_CHANNEL_ID,
        openScreen: String = "chat",
        themeColorInt: Int = 0,
        isBlueTheme: Boolean = false
    ) {
        try {
            if (openScreen == "private_chat") {
                ensurePrivateChatNotificationChannel(context)
            } else {
                ensureChatNotificationChannel(context)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_screen", openScreen)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val avatarBitmap = loadSenderAvatarBitmap(context, senderId)

            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_muscle)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

            if (themeColorInt != 0) {
                builder.setColor(themeColorInt)
            }
            if (avatarBitmap != null) {
                builder.setLargeIcon(avatarBitmap)
            }
            if (isBlueTheme) {
                builder.setSubText("Thème bleu")
            }

            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: Exception) {
        }
    }
}
