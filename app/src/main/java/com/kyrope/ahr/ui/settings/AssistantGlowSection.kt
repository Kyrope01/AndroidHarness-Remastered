package com.kyrope.ahr.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyrope.ahr.R
import com.kyrope.ahr.data.AssistantGlowStyle
import com.kyrope.ahr.ui.effects.beam.BeamSize
import com.kyrope.ahr.ui.effects.core.EffectTheme
import com.kyrope.ahr.ui.effects.beam.BorderBeam

/** How the digital assistant lights the screen while it works over other apps. */
@Composable
internal fun AssistantGlowSection(selected: AssistantGlowStyle, onSelect: (AssistantGlowStyle) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.assistant_glow_title), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.assistant_glow_subtitle),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistantGlowStyle.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { style -> GlowChoice(style, style == selected, { onSelect(style) }, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun GlowChoice(style: AssistantGlowStyle, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerLow,
        contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
        border = BorderStroke(1.dp, if (isSelected) scheme.primary else scheme.outlineVariant),
        modifier = modifier.selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                GlowPreview(style)
            }
            Text(stringResource(style.label), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A miniature of the assistant panel wearing the glow, so the choice can be judged in miniature. */
@Composable
private fun GlowPreview(style: AssistantGlowStyle) {
    val scheme = MaterialTheme.colorScheme
    when (style) {
        AssistantGlowStyle.PULSE_OUTSIDE,
        AssistantGlowStyle.PULSE_INSIDE,
        AssistantGlowStyle.BEAM,
        AssistantGlowStyle.LINE -> {
            val beam = when (style) {
                AssistantGlowStyle.PULSE_OUTSIDE -> BeamSize.PulseOutside
                AssistantGlowStyle.PULSE_INSIDE -> BeamSize.PulseInner
                AssistantGlowStyle.BEAM -> BeamSize.Md
                else -> BeamSize.Line
            }
            BorderBeam(
                size = beam,
                theme = EffectTheme.Auto,
                borderRadius = 10.dp,
                modifier = Modifier,
            ) {
                Box(
                    Modifier.size(width = 56.dp, height = 30.dp).clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(width = 16.dp, height = 3.dp).clip(RoundedCornerShape(2.dp))
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.5f)))
                }
            }
        }
        AssistantGlowStyle.VOICE -> Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(44.dp).background(
                    Brush.radialGradient(
                        colors = listOf(scheme.primary.copy(alpha = 0.55f), scheme.primary.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset.Unspecified,
                    ),
                    RoundedCornerShape(50),
                ),
            )
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
        }
        AssistantGlowStyle.OFF -> Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(width = 56.dp, height = 30.dp).clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.MicOff, contentDescription = null, tint = scheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
            }
        }
    }
}

private val AssistantGlowStyle.label: Int
    get() = when (this) {
        AssistantGlowStyle.PULSE_OUTSIDE -> R.string.assistant_glow_pulse_outside
        AssistantGlowStyle.PULSE_INSIDE -> R.string.assistant_glow_pulse_inside
        AssistantGlowStyle.BEAM -> R.string.assistant_glow_beam
        AssistantGlowStyle.LINE -> R.string.assistant_glow_line
        AssistantGlowStyle.VOICE -> R.string.assistant_glow_voice
        AssistantGlowStyle.OFF -> R.string.assistant_glow_off
    }
