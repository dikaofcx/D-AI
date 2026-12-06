package ai.dika.dai.agent

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/** Keeps the run visible and gives the user a stop action outside the app. */
class AgentForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        AgentNotifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_UPDATE -> {
                val status = intent.getStringExtra(EXTRA_STATUS) ?: "Agent is running"
                startForeground(
                    AgentNotifications.ID_AGENT,
                    AgentNotifications.agentNotification(this, status, active = true),
                )
            }

            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "ai.dika.dai.agent.START"
        const val ACTION_UPDATE = "ai.dika.dai.agent.UPDATE"
        const val ACTION_STOP = "ai.dika.dai.agent.STOP"
        const val EXTRA_STATUS = "status"

        fun start(context: Context, status: String) {
            val intent = Intent(context, AgentForegroundService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_STATUS, status)
            runCatching { context.startForegroundService(intent) }
        }

        fun update(context: Context, status: String) {
            val intent = Intent(context, AgentForegroundService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_STATUS, status)
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, AgentForegroundService::class.java).setAction(ACTION_STOP)
                )
            }
            AgentNotifications.cancel(context, AgentNotifications.ID_AGENT)
        }
    }
}
