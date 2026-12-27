package toledosolution.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Deep = Color(0xFF0B4F47)
val DeepBright = Color(0xFF0F766E)

/** For what needs attention. Also stands out on black. */
val Accent = Color(0xFFC2571A)

private val light = lightColorScheme(
    primary = Deep, onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EFEA), onPrimaryContainer = Deep,
    secondary = Color(0xFF3F6B65), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5EFEA), onSecondaryContainer = Deep,
    tertiary = Color(0xFF8F4210), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE3D3), onTertiaryContainer = Color(0xFF5C2A0A),
    background = Color(0xFFF5F8F7), onBackground = Color(0xFF14211F),
    surface = Color(0xFFF5F8F7), onSurface = Color(0xFF14211F),
    surfaceVariant = Color(0xFFE1EAE8), onSurfaceVariant = Color(0xFF4A5E5A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEDF3F1), surfaceContainerHigh = Color(0xFFE6EEEC),
    surfaceContainerHighest = Color(0xFFDFE9E6), outlineVariant = Color(0xFFCDDAD7),
)

/** Black and neutral greys, with colour only for accents. */
private val dark = darkColorScheme(
    primary = Color(0xFF6FD6C3), onPrimary = Color(0xFF04211D),
    primaryContainer = Color(0xFF2A2A2A), onPrimaryContainer = Color(0xFFF1F1F1),
    secondary = Color(0xFFC8C8C8), onSecondary = Color(0xFF1C1C1C),
    secondaryContainer = Color(0xFF303030), onSecondaryContainer = Color(0xFFF1F1F1),
    tertiary = Color(0xFFFFB48A), onTertiary = Color(0xFF3A1600),
    tertiaryContainer = Color(0xFF5C2A0A), onTertiaryContainer = Color(0xFFFFDCC8),
    background = Color.Black, onBackground = Color(0xFFEDEDED),
    surface = Color.Black, onSurface = Color(0xFFEDEDED), surfaceTint = Color.White,
    surfaceVariant = Color(0xFF262626), onSurfaceVariant = Color(0xFFB8B8B8),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF161616),
    surfaceContainer = Color.Black, surfaceContainerHigh = Color(0xFF202020),
    surfaceContainerHighest = Color(0xFF2A2A2A), outline = Color(0xFF8C8C8C), outlineVariant = Color(0xFF3A3A3A),
)

private val base = Typography()
private val type = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    // Material spaces letters widely, which makes long texts hard to read and labels too wide.
    bodyLarge = base.bodyLarge.copy(letterSpacing = 0.1.sp),
    bodyMedium = base.bodyMedium.copy(letterSpacing = 0.1.sp),
    bodySmall = base.bodySmall.copy(letterSpacing = 0.1.sp),
    labelMedium = base.labelMedium.copy(letterSpacing = 0.sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun AppTheme(darkMode: Boolean = false, content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (darkMode) dark else light,
    typography = type,
    shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp)),
    content = content,
)
