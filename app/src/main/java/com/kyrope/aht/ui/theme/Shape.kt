package com.kyrope.aht.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii for the flat, professional look.
 *
 * Softened to match the composer: cards and sheets sit at 18–22dp and small
 * controls at 10–14dp, so nothing in the app reads squarer than the message box.
 * True pills (composer, chips) are still created inline with CircleShape.
 */
val HarnessShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
