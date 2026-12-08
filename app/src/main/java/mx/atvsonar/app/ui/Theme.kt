package mx.atvsonar.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object C {
    val Accent = Color(0xFFFF7A00)
    val AccentDark = Color(0xFFB34700)
    val Bg = Color(0xFF121212)
    val Black = Color(0xFF000000)
    val Card = Color(0xFF242424)
    val CardHi = Color(0xFF2E2E2E)
    val Sheet = Color(0xFF282828)
    val Text = Color(0xFFFFFFFF)
    val Sub = Color(0xFFB3B3B3)
    val Dim = Color(0xFF7A7A7A)
    val Red = Color(0xFFF15E6C)
}

private val scheme = darkColorScheme(
    primary = C.Accent, onPrimary = Color.Black, secondary = C.Accent, onSecondary = Color.Black,
    background = C.Bg, onBackground = C.Text, surface = C.Bg, onSurface = C.Text,
    surfaceVariant = C.Card, onSurfaceVariant = C.Sub, surfaceContainer = C.Sheet,
    surfaceContainerHigh = C.Sheet, surfaceContainerHighest = C.CardHi, surfaceContainerLow = C.Card,
    outline = Color(0xFF535353), error = C.Red,
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 13.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun SonarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides C.Text, content = content,
        )
    }
}
