package com.example.service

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
import com.example.MainActivity
import com.example.R
import com.example.app.DaiApplication

class DaiForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val app = application as? DaiApplication
        when (intent?.action) {
            ACTION_PAUSE_OR_RESUME -> {
                val status = app?.container?.orchestrator?.state?.value?.activeTask?.status?.name
                if (status == "PAUSED") {
                    app.container.orchestrator.resumeTask()
                } else {
                    app?.container?.orchestrator?.pauseTask()
                }
            }
            ACTION_EMERGENCY_STOP -> {
                app?.container?.orchestrator?.cancelTask(emergency = true)
                app?.container?.captureManager?.stopProjection()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val withProjection = intent?.getBooleanExtra(EXTRA_MEDIA_PROJECTION, false) == true
        val notification = buildNotification(
            title = "D.A.I Autonomous Engine Active",
            body = if (withProjection) "Screen observation & agent execution ready" else "Agent execution & controls available"
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgsType = if (withProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.foreground_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.foreground_notification_channel_desc)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DaiForegroundService::class.java).setAction(ACTION_PAUSE_OR_RESUME),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, DaiForegroundService::class.java).setAction(ACTION_EMERGENCY_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Pause / Resume", pauseIntent)
            .addAction(0, "Emergency Stop", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "dai_agent_execution"
        private const val NOTIFICATION_ID = 4101
        const val ACTION_PAUSE_OR_RESUME = "com.example.dai.PAUSE_RESUME"
        const val ACTION_EMERGENCY_STOP = "com.example.dai.EMERGENCY_STOP"
        const val ACTION_STOP_SERVICE = "com.example.dai.STOP_SERVICE"
        const val EXTRA_MEDIA_PROJECTION = "extra_media_projection"

        fun start(context: Context, withMediaProjection: Boolean = false) {
            val intent = Intent(context, DaiForegroundService::class.java)
                .putExtra(EXTRA_MEDIA_PROJECTION, withMediaProjection)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DaiForegroundService::class.java))
        }
    }
}
