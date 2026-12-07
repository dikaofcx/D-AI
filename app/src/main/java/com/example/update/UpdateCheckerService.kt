package com.example.update

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.app.DaiApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Background-safe service that queries GitHub Releases API for the configured repository,
 * compares versions against the installed build, and posts a deep-linked update notification
 * when a newer signed APK release is ready.
 */
class UpdateCheckerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeCheckJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels()
        val checkingNotification = NotificationCompat.Builder(this, CHANNEL_UPDATES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Checking D.A.I Updates")
            .setContentText("Querying GitHub Releases...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_CHECKING_ID,
                checkingNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_CHECKING_ID, checkingNotification)
        }

        val manual = intent?.getBooleanExtra(EXTRA_MANUAL_CHECK, false) ?: false
        val overrideRepo = intent?.getStringExtra(EXTRA_REPO_SLUG)?.takeIf { it.isNotBlank() }

        activeCheckJob?.cancel()
        activeCheckJob = scope.launch {
            try {
                val app = applicationContext as? DaiApplication ?: return@launch
                val prefs = app.container.preferencesStore.preferences.first()
                val repoSlug = overrideRepo ?: prefs.githubRepoSlug
                val updater = app.container.appUpdater

                val result = updater.checkForUpdates(
                    repoSlug = repoSlug,
                    lastInstalledAssetId = prefs.lastInstalledReleaseAssetId,
                    silent = !manual
                )

                val release = result.getOrNull()
                val currentState = updater.state.value
                if (release != null && currentState.isUpdateAvailable && release.apkAsset != null) {
                    postUpdateAvailableNotification(release)
                }
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeCheckJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannels() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_UPDATES) == null) {
            val channel = NotificationChannel(
                CHANNEL_UPDATES,
                getString(R.string.update_notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.update_notification_channel_desc)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    @SuppressLint("MissingPermission")
    private fun postUpdateAvailableNotification(release: GitHubReleaseInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val asset = release.apkAsset ?: return

        val openDeepLink = Uri.parse(
            GitHubAppUpdater.buildUpdateDeepLinkUri(tagName = release.tagName, autoDownload = false)
        )
        val openIntent = Intent(Intent.ACTION_VIEW, openDeepLink, this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_UPDATE,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val installDeepLink = Uri.parse(
            GitHubAppUpdater.buildUpdateDeepLinkUri(tagName = release.tagName, autoDownload = true)
        )
        val installIntent = Intent(Intent.ACTION_VIEW, installDeepLink, this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val installPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_INSTALL_UPDATE,
            installIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val summary = release.body.trim().lineSequence().firstOrNull()?.take(110).orEmpty()
        val bodyText = buildString {
            append("${asset.name} (${GitHubAppUpdater.formatBytes(asset.sizeBytes)})")
            if (summary.isNotBlank()) {
                append(" — $summary")
            }
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_UPDATES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("D.A.I Update Available (${release.tagName})")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Install Update", installPendingIntent)
            .build()

        mgr.notify(NOTIFICATION_UPDATE_AVAILABLE_ID, notification)
    }

    companion object {
        const val CHANNEL_UPDATES = "dai_app_updates"
        private const val NOTIFICATION_CHECKING_ID = 4201
        private const val NOTIFICATION_UPDATE_AVAILABLE_ID = 4202
        private const val REQUEST_OPEN_UPDATE = 4211
        private const val REQUEST_INSTALL_UPDATE = 4212
        const val EXTRA_MANUAL_CHECK = "extra_manual_check"
        const val EXTRA_REPO_SLUG = "extra_repo_slug"

        fun startCheck(context: Context, manual: Boolean = false, repoSlug: String? = null): Boolean {
            val intent = Intent(context, UpdateCheckerService::class.java).apply {
                putExtra(EXTRA_MANUAL_CHECK, manual)
                if (!repoSlug.isNullOrBlank()) {
                    putExtra(EXTRA_REPO_SLUG, repoSlug)
                }
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }
    }
}
