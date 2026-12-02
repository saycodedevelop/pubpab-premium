package online.olilo.pubpab.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// โทนขาว-ดำแบบหน้าเว็บ PubPab
private val Light = lightColorScheme(
    primary = Color(0xFF171717),
    onPrimary = Color(0xFFFAFAFA),
    secondary = Color(0xFF404040),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0A0A0A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF71717A),
    surfaceContainer = Color(0xFFF4F4F5),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    outline = Color(0xFFE4E4E7),
    outlineVariant = Color(0xFFE4E4E7),
    error = Color(0xFFDC2626),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFAFAFA),
    onPrimary = Color(0xFF171717),
    secondary = Color(0xFFD4D4D4),
    background = Color(0xFF0A0A0A),
    onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFFAFAFA),
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceContainer = Color(0xFF171717),
    surfaceContainerHigh = Color(0xFF262626),
    outline = Color(0xFF2E2E2E),
    outlineVariant = Color(0xFF2E2E2E),
    error = Color(0xFFF87171),
)

@Composable
fun PubPabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
