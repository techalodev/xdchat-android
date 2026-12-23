package xdchat.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A text message queued optimistically on the device while sending (or waiting for retry after a network error). */
data class PendingMsg(
    val localId: Long,
    val text: String,
    val replyId: Long? = null,
    val replySenderId: Long? = null,
    val replyPreview: String? = null,
    val failed: String? = null,
)

@Composable
fun PendingBubble(item: PendingMsg, onRetry: () -> Unit, onDelete: () -> Unit) {
    val failed = item.failed != null
    val bg = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    val fg = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    val shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(horizontalAlignment = Alignment.End) {
            Column(
                Modifier.widthIn(max = 300.dp).clip(shape).background(bg).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if (!item.replyPreview.isNullOrBlank()) {
                    Text(
                        item.replyPreview,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = fg.copy(alpha = 0.75f),
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(item.text, style = MaterialTheme.typography.bodyMedium, color = fg)
                Row(
                    Modifier.align(Alignment.End).padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.Schedule,
                        contentDescription = if (failed) "Failed" else "Sending",
                        modifier = Modifier.size(14.dp),
                        tint = fg.copy(alpha = 0.8f),
                    )
                    Text(
                        if (failed) item.failed else "Sending…",
                        style = MaterialTheme.typography.labelSmall,
                        color = fg.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (failed) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    IconButton(onClick = onRetry, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, "Retry", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Delete, "Remove", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
