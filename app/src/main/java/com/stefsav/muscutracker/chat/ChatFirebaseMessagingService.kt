package com.stefsav.muscutracker.chat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.stefsav.muscutracker.MainActivity

class ChatFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // On enregistrera ce token côté Firebase à l'étape suivante
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val mySenderId = getOrCreateChatSenderId(this)
        val senderId = data["senderId"].orEmpty()

        // Ne pas notifier si le message vient de cet appareil
        if (senderId.isNotBlank() && senderId == mySenderId) return

        val title = data["author"]?.takeIf { it.isNotBlank() }
            ?.let { "Tchat • $it" }
            ?: remoteMessage.notification?.title
            ?: "Tchat général"

        val body = data["text"]?.takeIf { it.isNotBlank() }
            ?: remoteMessage.notification?.body
            ?: return

        showPushNotification(this, title, body)
    }

    private fun showPushNotification(context: Context, title: String, body: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    "muscu_tracker_chat_channel",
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

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_screen", "chat")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                body.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(context, "muscu_tracker_chat_channel")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            NotificationManagerCompat.from(context).notify(body.hashCode(), notif)
        } catch (_: Exception) {
        }
    }
}
