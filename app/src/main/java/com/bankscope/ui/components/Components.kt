package com.bankscope.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bankscope.ui.theme.CardShape

/** An iOS "grouped" inset card: rounded container holding a column of [GroupedRow]s. */
@Composable
fun GroupedCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

/** A single row inside a [GroupedCard], with an optional bottom divider inset from the edge. */
@Composable
fun GroupedRow(
    showDivider: Boolean = true,
    verticalPadding: Dp = 14.dp,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = verticalPadding)) { content() }
        if (showDivider) {
            HorizontalDivider(
                Modifier.padding(start = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        }
    }
}

/**
 * A pill-shaped segmented control with a sliding selection highlight — the Compose
 * equivalent of UISegmentedControl, used in place of Material's flat tab row.
 */
@Composable
fun PillSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // The selected segment sits above its track: white in light mode, a lighter grey in dark mode.
    val raised = if (isDarkScheme()) Color(0xFF545458) else MaterialTheme.colorScheme.surface
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(3.dp)) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Surface(
                    onClick = { onSelect(index) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) raised else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier.weight(1f).semantics { this.selected = selected; role = Role.Tab }
                ) {
                    Box(Modifier.heightIn(min = 42.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Small heading above a [GroupedCard]. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, top = 8.dp).semantics { heading() }
    )
}

/** One line of text that shrinks instead of wrapping or being cut off, for large amounts. */
@Composable
fun FitText(text: String, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val fitted = remember(text, style, width) {
            var size = style.fontSize.value
            while (size > 14f && measurer.measure(text, style.copy(fontSize = size.sp), softWrap = false, maxLines = 1).size.width > width) size -= 1f
            style.copy(fontSize = size.sp)
        }
        Text(text, style = fitted, color = color, maxLines = 1, softWrap = false)
    }
}

/** What a screen shows when it has nothing to list: what's missing, why, and the way forward. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

@Composable
private fun isDarkScheme() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Sheets are separate windows that follow the phone's theme; make their system icons follow the app's. */
@Composable
fun SheetSystemBars() {
    val view = LocalView.current
    val light = !isDarkScheme()
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightNavigationBars = light
                isAppearanceLightStatusBars = light
            }
        }
    }
}

/** With large system text, amounts move to their own line instead of squeezing the name. */
@Composable
fun largeText(): Boolean = LocalDensity.current.fontScale > 1.25f

fun plural(count: Int, one: String, many: String = one + "s") = "$count ${if (count == 1) one else many}"
