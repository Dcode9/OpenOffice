package com.dcode9.openoffice.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dcode9.openoffice.data.DocumentType

// OpenOffice Emerald-anchored Expressive Palette (fallback when Dynamic Color is off or Android < 12)
private val EmeraldLightColorScheme = expressiveLightColorScheme().copy(
    primary = Color(0xFF047857),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA7F3D0),
    onPrimaryContainer = Color(0xFF022C22),
    secondary = Color(0xFF0F766E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF042F2E),
    tertiary = Color(0xFFB45309),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF451A03),
    surface = Color(0xFFF6FBF8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF6F2),
    surfaceContainer = Color(0xFFE7F0EB),
    surfaceContainerHigh = Color(0xFFDFEAE4),
    surfaceContainerHighest = Color(0xFFD6E4DC)
)

private val EmeraldDarkColorScheme = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF115E59),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    surface = Color(0xFF0D1411),
    surfaceContainerLowest = Color(0xFF080E0C),
    surfaceContainerLow = Color(0xFF131D19),
    surfaceContainer = Color(0xFF192520),
    surfaceContainerHigh = Color(0xFF21302A),
    surfaceContainerHighest = Color(0xFF2A3B34)
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

private val ExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    )
)

data class FormatVisualStyle(
    val containerColor: Color,
    val accentColor: Color,
    val shape: Shape
)

@Composable
fun formatVisualStyle(type: DocumentType, isDark: Boolean): FormatVisualStyle {
    return when (type) {
        DocumentType.PDF -> FormatVisualStyle(
            containerColor = if (isDark) Color(0xFF4C111A) else Color(0xFFFEE2E2),
            accentColor = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626),
            shape = MaterialShapes.SoftBurst.toShape()
        )
        DocumentType.WORD -> FormatVisualStyle(
            containerColor = if (isDark) Color(0xFF102A4C) else Color(0xFFDBEAFE),
            accentColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF2563EB),
            shape = MaterialShapes.Cookie7Sided.toShape()
        )
        DocumentType.EXCEL -> FormatVisualStyle(
            containerColor = if (isDark) Color(0xFF063A2B) else Color(0xFFD1FAE5),
            accentColor = if (isDark) Color(0xFF6EE7B7) else Color(0xFF059669),
            shape = MaterialShapes.Clover4Leaf.toShape()
        )
        DocumentType.POWERPOINT -> FormatVisualStyle(
            containerColor = if (isDark) Color(0xFF4A2508) else Color(0xFFFEF3C7),
            accentColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFD97706),
            shape = MaterialShapes.Sunny.toShape()
        )
    }
}

@Composable
fun OpenOfficeTheme(
    darkModeSetting: String = "system",
    useDynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = when (darkModeSetting) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> EmeraldDarkColorScheme
        else -> EmeraldLightColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ExpressiveShapes,
        typography = ExpressiveTypography,
        content = content
    )
}
