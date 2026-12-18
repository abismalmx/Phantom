package dev.phantom.app.ui.vault

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.phantom.app.R

val PhantomStatusOk = Color(0xFF34D399)
val PhantomStatusWarning = Color(0xFFFBBF24)

private val PhantomDark = darkColorScheme(
    primary = Color(0xFF5B9DFF), onPrimary = Color(0xFF071426),
    primaryContainer = Color(0xFF193252), onPrimaryContainer = Color(0xFFD5E6FF),
    secondary = Color(0xFFAEC6E6), onSecondary = Color(0xFF102133),
    secondaryContainer = Color(0xFF243449), onSecondaryContainer = Color(0xFFD9E7F6),
    tertiary = Color(0xFFB8C8D9), onTertiary = Color(0xFF152434),
    tertiaryContainer = Color(0xFF273646), onTertiaryContainer = Color(0xFFDCE6F1),
    background = Color(0xFF0A0D12), onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF141922), onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF19222E), onSurfaceVariant = Color(0xFFA3AFBF),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF0A0D12), surfaceContainerLow = Color(0xFF10151D),
    surfaceContainer = Color(0xFF141922), surfaceContainerHigh = Color(0xFF19222E),
    surfaceContainerHighest = Color(0xFF222D3C),
    outline = Color(0xFF64748B), outlineVariant = Color(0xFF2A3544),
    inverseSurface = Color(0xFFE3EAF3), inverseOnSurface = Color(0xFF141922),
    inversePrimary = Color(0xFF2456B8),
    error = Color(0xFFFB7185), onError = Color(0xFF320C17),
    errorContainer = Color(0xFF401B29), onErrorContainer = Color(0xFFFFD9E1)
)

private val DisplayFont = FontFamily(Font(R.font.phantom_display))
private val InterfaceFont = FontFamily(Font(R.font.phantom_body))
private val PhantomTypography = Typography(
    displaySmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 42.sp),
    headlineLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = InterfaceFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = InterfaceFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = InterfaceFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = InterfaceFont, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = InterfaceFont, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = InterfaceFont, fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = InterfaceFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = InterfaceFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = InterfaceFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp)
)

@Composable
fun PhantomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PhantomDark,
        typography = PhantomTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(28.dp)
        ),
        content = {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides PhantomDark.onBackground,
                content = content
            )
        }
    )
}
