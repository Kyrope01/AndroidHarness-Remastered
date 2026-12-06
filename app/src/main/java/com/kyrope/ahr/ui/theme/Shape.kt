package com.kyrope.ahr.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii for the flat, professional look.
 *
 * Softened to match the composer: cards and sheets sit at 18–22dp and small
 * controls at 10–14dp, so nothing in the app reads squarer than the message box.
 * Fully round pills are gone: [HarnessCorner] keeps every control at the composer's radius.
 */
val HarnessShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The app's one rounded-corner radius for capsules and controls: the same 20dp the
 * message composer uses. Pills (fully round sides) read as a different design
 * language next to it, so anything that wants a "rounded" or "pill" shape comes
 * here instead — a 40dp-tall control ends up properly rounded, not an oval.
 */
val HarnessCorner: Dp = 20.dp

/** A rounded rectangle at [HarnessCorner], for anything that used to be a pill. */
val HarnessRoundedShape: Shape = RoundedCornerShape(HarnessCorner)

/**
 * Milder corner for compact control rows (sidebar buttons, toggles, segmented
 * controls, tool tiles): rectangular with gently rounded corners, like the composer.
 * Smaller than [HarnessCorner] so short controls don't read as stadiums.
 */
val HarnessControlCorner: Dp = 16.dp

/** A rounded rectangle at [HarnessControlCorner], for compact controls. */
val HarnessControlShape: Shape = RoundedCornerShape(HarnessControlCorner)

/** A circular badge at [size]; the only place a true circle still belongs. */
fun harnessCircle(size: Dp): Shape = RoundedCornerShape(size / 2)
