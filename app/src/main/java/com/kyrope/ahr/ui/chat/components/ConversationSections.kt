package com.kyrope.ahr.ui.chat.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import com.kyrope.ahr.data.ConversationConfig

@Composable
internal fun ConversationModeLabel(config: ConversationConfig, workspaceName: String? = null) {
    val workspace = workspaceName?.takeIf { it.isNotBlank() } ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Outlined.FolderOpen, null,
            Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(workspace, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}
