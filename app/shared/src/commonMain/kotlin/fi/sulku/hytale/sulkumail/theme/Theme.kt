package fi.sulku.hytale.sulkumail.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun AppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) darkScheme else lightColorScheme(),
        shapes = shapes,
    ) {
        Surface(content = content)
    }
}

private val shapes = Shapes(
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private val discordBlue = Color(0xFF7289DA)
private val discordDrawer = Color(0xFF2F3136)
private val discordContent = Color(0xFF36393F)

private val darkScheme = darkColorScheme(
    primary = discordBlue, // buttons, tab bar
    onPrimary = Color(0xFF001634),
    primaryContainer = Color(0xFF7491C7),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFFC2CBE0),
    onSecondary = Color(0xFF0D1626),
    secondaryContainer = Color(0xFF8891A5), // drawer selection
    onSecondaryContainer = Color(0xFF000000),
    tertiary = Color(0xFF96D2FA),
    onTertiary = Color(0xFF001826),
    tertiaryContainer = Color(0xFF5B97BD),
    onTertiaryContainer = Color(0xFF000000),
    error = Color(0xFFFFBAB1),
    onError = Color(0xFF370001),
    errorContainer = Color(0xFFFF5449),
    onErrorContainer = Color(0xFF000000),
    background = discordContent,
    onBackground = Color(0xFFE2E2E9),
    surface = discordContent, // screen background
    onSurface = Color(0xFFFBFAFF),
    surfaceVariant = Color(0xFF4F545C),
    onSurfaceVariant = Color(0xFFC8CAD4), // secondary text, search
    outline = Color(0xFFA0A3AC),
    outlineVariant = Color(0xFF80838C), // dividers
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = discordContent,
    inversePrimary = Color(0xFF294878),
    surfaceDim = discordDrawer,
    surfaceBright = Color(0xFF4F545C),
    surfaceContainerLowest = Color(0xFF202225),
    surfaceContainerLow = discordDrawer, // side drawer
    surfaceContainer = Color(0xFF393C43),
    surfaceContainerHigh = Color(0xFF3F4248), // dialogs
    surfaceContainerHighest = Color(0xFF40444B), // cards
)
