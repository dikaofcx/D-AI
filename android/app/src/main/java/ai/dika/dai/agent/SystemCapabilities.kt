package ai.dika.dai.agent

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import ai.dika.dai.core.Capabilities

/** Live permission/state snapshot handed to the Rust validator before any action. */
object SystemCapabilities {

    fun snapshot(context: Context): Capabilities = Capabilities(
        accessibility = accessibilityEnabled(context),
        overlay = Settings.canDrawOverlays(context),
        capture = ScreenCaptureService.isActive,
        internet = online(context),
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
    )

    fun accessibilityEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return AccessibilityBridge.connected
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val ours = enabled.any { info ->
            info.resolveInfo.serviceInfo.packageName == context.packageName &&
                info.resolveInfo.serviceInfo.name == DaiAccessibilityService::class.java.name
        }
        return ours || AccessibilityBridge.connected
    }

    fun online(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
