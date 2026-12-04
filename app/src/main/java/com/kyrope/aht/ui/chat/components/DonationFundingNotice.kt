package com.kyrope.aht.ui.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyrope.aht.HarnessApp
import com.kyrope.aht.R
import com.kyrope.aht.ui.common.ExpressiveIconButton
import com.kyrope.aht.ui.theme.expressiveEffectsSpec
import com.kyrope.aht.ui.theme.expressiveSpatialSpec
import kotlinx.coroutines.launch

/**
 * The funding line plus the Donate and Discord chips. The new-conversation screen is
 * now the AH mark alone, so these live in the navigation drawer's footer instead.
 */
@Composable
internal fun DonationFundingNotice() {
    Column {
        FundingMessage()
        SupportRow()
    }
}

@Composable
private fun FundingMessage() {
    val context = LocalContext.current
    val settings = remember(context) { (context.applicationContext as HarnessApp).container.settings }
    // Wait for the saved preference, so a dismissed message never flashes on a new chat.
    val dismissed by settings.donationNoticeDismissed.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    AnimatedVisibility(
        visible = !dismissed,
        enter = expandVertically(animationSpec = expressiveSpatialSpec()) + fadeIn(animationSpec = expressiveEffectsSpec()),
        exit = shrinkVertically(animationSpec = expressiveSpatialSpec()) + fadeOut(animationSpec = expressiveEffectsSpec()),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top) {
            Text(stringResource(R.string.donate_funding_message),
                Modifier.weight(1f).padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            ExpressiveIconButton(onClick = { scope.launch { settings.setDonationNoticeDismissed(true) } }) {
                Icon(Icons.Outlined.Close, stringResource(R.string.donate_dismiss_message))
            }
        }
    }
}

/** Donation and community: two quiet chips, side by side. */
@Composable
internal fun SupportRow() {
    val context = LocalContext.current
    val noBrowserCoffee = stringResource(R.string.ui_no_browser_available_visit_buymeacoffee_com_sanuj7)
    val noBrowserDiscord = stringResource(R.string.discord_no_browser)
    fun open(url: String, fallback: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, fallback, Toast.LENGTH_LONG).show()
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        SupportChip(
            painterResource(R.drawable.ic_buy_me_a_coffee), Color(0xFFFFDD00), null,
            stringResource(R.string.ui_donate), stringResource(R.string.ui_open_buy_me_a_coffee),
        ) { open(DONATION_URL, noBrowserCoffee) }
        SupportChip(
            painterResource(R.drawable.ic_discord), DiscordBlurple, Color.White,
            stringResource(R.string.chat_support_discord), stringResource(R.string.discord_open_invite),
        ) { open(DISCORD_INVITE_URL, noBrowserDiscord) }
    }
}

@Composable
private fun SupportChip(icon: Painter, badge: Color, tint: Color?, label: String, clickLabel: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(start = 8.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).background(badge, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            if (tint != null) Icon(icon, null, Modifier.size(14.dp), tint = tint)
            else Image(icon, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
    }
}
