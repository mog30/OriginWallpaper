package com.wiggle.ui

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.wiggle.ui.theme.AppLanguage
import java.util.Locale

val LocalLocalizedContext = staticCompositionLocalOf<Context> {
    error("LocalLocalizedContext not provided")
}

@Composable
fun ProvideLocalizedStrings(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, language) {
        when (language) {
            AppLanguage.SYSTEM -> baseContext
            AppLanguage.RU -> createLocaleContext(baseContext, "ru")
            AppLanguage.EN -> createLocaleContext(baseContext, "en")
        }
    }
    CompositionLocalProvider(LocalLocalizedContext provides localizedContext) {
        content()
    }
}

@Composable
fun tr(@StringRes resId: Int, vararg formatArgs: Any): String {
    val ctx = LocalLocalizedContext.current
    return if (formatArgs.isEmpty()) {
        ctx.getString(resId)
    } else {
        ctx.getString(resId, *formatArgs)
    }
}

private fun createLocaleContext(base: Context, langTag: String): Context {
    val locale = Locale.forLanguageTag(langTag)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    return base.createConfigurationContext(config)
}
