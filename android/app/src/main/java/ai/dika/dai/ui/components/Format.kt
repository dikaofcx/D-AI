package ai.dika.dai.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import ai.dika.dai.core.TaskStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun relativeTime(timestamp: Long): String {
    if (timestamp <= 0) return "—"
    val delta = System.currentTimeMillis() - timestamp
    return when {
        delta < 60_000 -> "just now"
        delta < 3_600_000 -> "${delta / 60_000} min ago"
        delta < 86_400_000 -> "${delta / 3_600_000} h ago"
        delta < 7 * 86_400_000 -> "${delta / 86_400_000} d ago"
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timestamp))
    }
}

fun clockTime(timestamp: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))

@Composable
fun statusColor(status: TaskStatus): Color = when (status) {
    TaskStatus.Completed -> MaterialTheme.colorScheme.secondary
    TaskStatus.Failed -> MaterialTheme.colorScheme.error
    TaskStatus.Cancelled -> MaterialTheme.colorScheme.onSurfaceVariant
    TaskStatus.Paused -> MaterialTheme.colorScheme.tertiary
    TaskStatus.WaitingConfirmation -> MaterialTheme.colorScheme.tertiary
    TaskStatus.Running, TaskStatus.Verifying, TaskStatus.Planning -> MaterialTheme.colorScheme.primary
    TaskStatus.Created -> MaterialTheme.colorScheme.onSurfaceVariant
}
