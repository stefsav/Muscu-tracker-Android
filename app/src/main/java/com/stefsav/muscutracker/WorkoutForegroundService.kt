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
import androidx.core.app.ServiceCompat

class WorkoutForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                try {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {
                }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val setsCount = intent?.getIntExtra(EXTRA_SETS_COUNT, 0) ?: 0
                val volumeKg = intent?.getDoubleExtra(EXTRA_VOLUME_KG, 0.0) ?: 0.0
                val notification = buildNotification(setsCount, volumeKg)
                try {
                    val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
                } catch (_: Exception) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
        }
    }

    private fun buildNotification(setsCount: Int, volumeKg: Double): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_screen", "workout")
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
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
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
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
            manager?.createNotificationChannel(channel)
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
            try {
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
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
