package me.phone.action.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = IndigoOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = IndigoPrimaryDark,
    secondary = MintAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F7F2),
    onSecondaryContainer = Color(0xFF0B635A),
    tertiary = SignalAmber,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceMuted,
    outline = LightOutline,
    error = DangerRed,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8B8BFF),
    onPrimary = Color(0xFF0E0F24),
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = Color(0xFFE5E4FF),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF052E2A),
    secondaryContainer = Color(0xFF0F4C45),
    onSecondaryContainer = Color(0xFFBFF7EE),
    tertiary = SignalAmber,
    onTertiary = Color(0xFF2A1700),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    outline = DarkOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF2D0808)
)

val PhoneActionShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun PhoneActionTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = PhoneActionTypography,
        shapes = PhoneActionShapes,
        content = content
    )
}
