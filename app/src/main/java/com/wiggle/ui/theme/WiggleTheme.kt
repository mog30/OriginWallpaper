package com.wiggle.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont

enum class AppLanguage {
    SYSTEM,
    RU,
    EN
}

private val GoogleSansFlexFont = GoogleFont("Google Sans Flex")

val WiggleFontFamily = FontFamily(
    Font(
        googleFont = GoogleSansFlexFont,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        googleFont = GoogleSansFlexFont,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        googleFont = GoogleSansFlexFont,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        googleFont = GoogleSansFlexFont,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

private val BaseTypography = Typography()

val WiggleTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = WiggleFontFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = WiggleFontFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = WiggleFontFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = WiggleFontFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = WiggleFontFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = WiggleFontFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = WiggleFontFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = WiggleFontFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = WiggleFontFamily),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = WiggleFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = WiggleFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = WiggleFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = WiggleFontFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = WiggleFontFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = WiggleFontFamily)
)

@Composable
fun WiggleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> darkColorScheme()
        else -> expressiveLightColorScheme()
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = WiggleTypography,
        content = content
    )
}
