package app.childinet.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/** Colors are taken from the artwork: the night sky of the header, the mint arc and amber Wi‑Fi of the icon. */
object Palette {
    val Night = Color(0xFF0F1D3F)
    val NightDeep = Color(0xFF0A1433)
    val Card = Color(0xFF172650)
    val CardHigh = Color(0xFF1F305F)
    val Outline = Color(0xFF2B3D73)
    val Text = Color(0xFFEEF1FF)
    val TextDim = Color(0xFFA6AFD6)

    /** Online. */
    val Mint = Color(0xFF7ED8B8)
    /** Playing: counting down to the block. */
    val Amber = Color(0xFFF5A83E)
    /** On a break: offline by timer. */
    val Lavender = Color(0xFFAFA2FF)
    /** Offline without a timer / error. */
    val Coral = Color(0xFFFF7282)
}

private val scheme = darkColorScheme(
    primary = Palette.Mint,
    onPrimary = Color(0xFF0B2A21),
    secondary = Palette.Amber,
    onSecondary = Color(0xFF2B1700),
    tertiary = Palette.Lavender,
    onTertiary = Color(0xFF1C1257),
    background = Palette.Night,
    onBackground = Palette.Text,
    surface = Palette.Card,
    onSurface = Palette.Text,
    surfaceVariant = Palette.CardHigh,
    onSurfaceVariant = Palette.TextDim,
    surfaceContainerLowest = Palette.NightDeep,
    surfaceContainerLow = Palette.Night,
    surfaceContainer = Palette.Card,
    surfaceContainerHigh = Palette.CardHigh,
    surfaceContainerHighest = Palette.CardHigh,
    outline = Palette.Outline,
    outlineVariant = Palette.Outline,
    error = Palette.Coral,
    onError = Color(0xFF3A0008),
    errorContainer = Color(0xFF4A1C2E),
    onErrorContainer = Color(0xFFFFD9DE),
    inverseSurface = Palette.Text,
    inverseOnSurface = Palette.Night,
)

private val typography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** A single night theme: the artwork is dark and would look out of place in a light theme. */
@Composable
fun ChildInetTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
