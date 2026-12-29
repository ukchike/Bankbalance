package com.bankscope.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Apple favours generously rounded, continuous corners over Material's sharper defaults.
val AppleShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** The only three corner sizes used in the app. */
val CardShape = RoundedCornerShape(18.dp)
val ControlShape = RoundedCornerShape(12.dp)
val DialogShape = RoundedCornerShape(20.dp)
