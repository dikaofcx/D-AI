package ai.dika.dai.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import ai.dika.dai.MainActivity
import ai.dika.dai.R

/** One place for channels and the two notifications the agent posts. */
object AgentNotifications {
    const val CHANNEL_AGENT = "dai_agent"
    const val CHANNEL_CAPTURE = "dai_capture"
    const val ID_AGENT = 1001
    const val ID_CAPTURE = 1002

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_AGENT, "Agent activity", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows what D.A.I is doing, with a stop action."
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_CAPTURE, "Screen capture", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Required while the agent reads the screen with OCR."
            }
        )
    }

    fun agentNotification(context: Context, status: String, active: Boolean): Notification {
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            context, 1, Intent(context, AgentForegroundService::class.java).setAction(AgentForegroundService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_AGENT)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(status)
            .setOngoing(active)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun captureNotification(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("D.A.I is reading the screen")
            .setContentText("Screen capture is active until you stop the agent.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    fun post(context: Context, id: Int, notification: Notification) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.notify(id, notification)
        }
    }

    fun cancel(context: Context, id: Int) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(id)
        }
    }
}
