package com.stefsav.muscutracker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class WorkoutForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val setsCount = intent?.getIntExtra(EXTRA_SETS_COUNT, 0) ?: 0
                val volumeKg = intent?.getDoubleExtra(EXTRA_VOLUME_KG, 0.0) ?: 0.0
                val notification = buildNotification(setsCount, volumeKg)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_FITNESS
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                return START_STICKY
            }
        }
    }

    private fun buildNotification(setsCount: Int, volumeKg: Double): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val contentText = if (setsCount > 0) {
            "$setsCount série(s) • ${volumeKg.toInt()} kg"
        } else {
            "Séance en cours en arrière-plan"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Muscu Tracker")
            .setContentText(contentText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Séance en cours",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Maintient la séance de musculation active en arrière-plan"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "muscu_workout_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START_OR_UPDATE = "com.stefsav.muscutracker.action.START_OR_UPDATE"
        const val ACTION_STOP = "com.stefsav.muscutracker.action.STOP"
        const val EXTRA_SETS_COUNT = "extra_sets_count"
        const val EXTRA_VOLUME_KG = "extra_volume_kg"

        fun startOrUpdate(context: Context, setsCount: Int, volumeKg: Double) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_SETS_COUNT, setsCount)
                putExtra(EXTRA_VOLUME_KG, volumeKg)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
