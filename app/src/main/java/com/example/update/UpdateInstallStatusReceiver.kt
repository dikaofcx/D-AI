package com.example.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import androidx.core.content.IntentCompat
import com.example.app.DaiApplication
import com.example.overlay.FloatingOverlayService

/**
 * Handles commit callbacks from Android's [PackageInstaller] session API.
 * Clears any floating overlay windows before launching user confirmation intents
 * so Android's tapjacking/overlay security guard never blocks in-app APK updates.
 */
class UpdateInstallStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val updater = (context.applicationContext as? DaiApplication)?.container?.appUpdater

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                )
                if (confirmIntent != null) {
                    // Stop any active SYSTEM_ALERT_WINDOW overlay before showing the system installer dialog
                    // so Android does not trigger overlay/screen-share security blocks.
                    if (FloatingOverlayService.isRunning.value) {
                        FloatingOverlayService.stop(context.applicationContext)
                    }
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching {
                        context.startActivity(confirmIntent)
                        updater?.onInstallerPendingUserAction()
                    }.onFailure { err ->
                        Log.e(TAG, "Failed to launch PackageInstaller confirmation UI", err)
                        updater?.onInstallFailed("Could not open Android install prompt: ${err.message ?: "Unknown error"}")
                    }
                } else {
                    updater?.onInstallFailed("System installer confirmation intent was missing.")
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                updater?.onInstallSucceeded()
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                updater?.onInstallFailed("Update installation cancelled.")
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                updater?.onInstallFailed(
                    "Signing certificate or package conflicts with the installed app. " +
                        "Uninstall the previous D.A.I build once, then install this release APK."
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                updater?.onInstallFailed("Not enough free storage space to install update.")
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                updater?.onInstallFailed(
                    "Installation blocked by system security${if (rawMessage.isNotBlank()) ": $rawMessage" else "."}"
                )
            }

            else -> {
                val detail = rawMessage.ifBlank { "PackageInstaller error code $status" }
                updater?.onInstallFailed("APK installation failed: $detail")
            }
        }
    }

    companion object {
        private const val TAG = "UpdateInstallReceiver"
        const val ACTION_INSTALL_STATUS = "com.example.dai.action.UPDATE_INSTALL_STATUS"
    }
}
