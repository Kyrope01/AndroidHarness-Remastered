package com.kyrope.ahr.ui.chat.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyrope.ahr.R
import com.kyrope.ahr.ui.theme.HarnessCorner

/** Compact origin badge attached to the first message of a chat that was carried over from another one. */
@Composable
internal fun ChatFromChatBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = androidx.compose.foundation.shape.RoundedCornerShape(HarnessCorner),
        color = scheme.secondaryContainer.copy(alpha = .6f), contentColor = scheme.onSecondaryContainer,
        modifier = modifier) {
        Row(Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.chat_from_chat), style = MaterialTheme.typography.labelSmall)
            Icon(painterResource(R.drawable.ic_chat_chevron_right), null, Modifier.size(14.dp))
        }
    }
}
