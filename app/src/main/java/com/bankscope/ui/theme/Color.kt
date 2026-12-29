package com.bankscope.ui.theme

import androidx.compose.ui.graphics.Color

// iOS 17/18-inspired palette. "System" colors approximate Apple's HIG values.
object AppleColors {
    val SystemBlue = Color(0xFF0A84FF)
    val SystemGreen = Color(0xFF30D158)
    val SystemRed = Color(0xFFFF453A)
    val SystemOrange = Color(0xFFFF9F0A)
    val SystemIndigo = Color(0xFF5E5CE6)
    val SystemTeal = Color(0xFF40C8E0)

    // Darker variants (Apple's "accessible" system colours) for text on light backgrounds; the
    // standard ones above are only about 2:1 to 3.7:1 on white, below the 4.5:1 WCAG minimum.
    val AccessibleBlue = Color(0xFF0062CC)
    val AccessibleGreen = Color(0xFF19722F)
    val AccessibleRed = Color(0xFFC4000F)
    val AccessibleOrange = Color(0xFFA84300)

    val LightBackground = Color(0xFFF2F2F7) // systemGroupedBackground
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFE3E3E9)
    val LightOnBackground = Color(0xFF1C1C1E)
    val LightOnSurfaceVariant = Color(0xFF606066)
    val LightSeparator = Color(0xFFD9D9DE)
    /** Edges of controls (switches, text fields): at least 3:1 on white, as WCAG asks for controls. */
    val LightControl = Color(0xFF85858B)

    val DarkBackground = Color(0xFF000000)
    val DarkSurface = Color(0xFF1C1C1E)
    val DarkSurfaceVariant = Color(0xFF2C2C2E)
    val DarkOnBackground = Color(0xFFF2F2F7)
    val DarkOnSurfaceVariant = Color(0xFF9B9BA1)
    val DarkSeparator = Color(0xFF38383A)
    val DarkControl = Color(0xFF77777D)
}
