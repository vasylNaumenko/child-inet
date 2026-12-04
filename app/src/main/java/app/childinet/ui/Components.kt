package app.childinet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Round avatar with the first letter of [name] on a [color] gradient. */
@Composable
fun Avatar(name: String, color: Color, size: Dp = 52.dp) {
    Box(
        Modifier.size(size).background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f))), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val style = if (size >= 48.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = style.copy(fontWeight = FontWeight.Bold),
            color = Palette.NightDeep,
        )
    }
}

/** Warning card with an optional text action. */
@Composable
fun WarningCard(text: String, modifier: Modifier = Modifier, action: Pair<String, () -> Unit>? = null) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = Palette.Coral)
            Spacer(Modifier.width(12.dp))
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            action?.let { (label, onClick) -> TextButton(onClick = onClick) { Text(label, color = Palette.Coral) } }
        }
    }
}

/** Filled button in an accent [color] with dark text. */
@Composable
fun accentColors(color: Color): ButtonColors =
    ButtonDefaults.buttonColors(containerColor = color, contentColor = Palette.NightDeep)

/** Outlined button tinted with an accent [color]. */
@Composable
fun AccentOutlinedButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled,
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(text, maxLines = 1) }
}
