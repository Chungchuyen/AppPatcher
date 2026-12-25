// Material component conventions follow tiann/KernelSU (GPL-3.0); see NOTICE.txt.
package com.apppatcher.module.ui

import android.app.Activity
import android.view.WindowInsetsController
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toDrawable
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme

val LocalUiStyle = staticCompositionLocalOf { UiStyle.default }
val LocalAccent = staticCompositionLocalOf { Color(0xFF1A8CFF) }

/** Theme Coogle gốc (CoogleTheme.kt của OnePlus Ace3V): thẻ/nút COUI nguyên
 *  bản, chỉ map accent + nền (AMOLED đen tuyền, thẻ nâng nhẹ). */
@Composable
fun AppPatcherCoogleTheme(
    style: UiStyle,
    sharedTheme: String = "auto",
    sharedAccent: String = "",
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (sharedTheme) {
        "light" -> false
        "dark", "amoled" -> true
        else -> systemDark
    }
    val amoled = sharedTheme == "amoled"
    val accent = remember(sharedAccent) {
        sharedAccent.takeIf { it.length == 6 }
            ?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
    }
    LaunchedEffect(dark, amoled, style) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val bg = when {
            amoled -> 0xFF000000.toInt()
            dark -> -0xededee
            else -> -0xa0908
        }
        activity.window.setBackgroundDrawable(bg.toDrawable())
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        activity.window.insetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
    }
    CompositionLocalProvider(
        LocalUiStyle provides style,
        LocalAccent provides (accent ?: Color(0xFF1A8CFF))
    ) {
        if (style.isCouiLike) {
            val controller = remember(sharedTheme, accent, style) {
                ThemeController(
                    colorSchemeMode = when (sharedTheme) {
                        "light" -> ColorSchemeMode.Light
                        "dark", "amoled" -> ColorSchemeMode.Dark
                        else -> ColorSchemeMode.System
                    },
                    lightColors = if (accent != null) lightColorScheme(primary = accent)
                        else lightColorScheme(),
                    darkColors = darkColorScheme(
                        primary = accent ?: Color(0xFF1A8CFF),
                        background = if (amoled) Color.Black else Color(0xFF0F1012),
                        card = if (amoled) Color(0x24FFFFFF) else Color(0x1AFFFFFF),
                        cardBackground = if (amoled) Color(0x24FFFFFF) else Color(0x1AFFFFFF),
                        secondaryContainer = if (amoled) Color(0x2EFFFFFF) else Color(0x26FFFFFF),
                    ),
                )
            }
            COUITheme(controller, content = content)
        } else {
            val base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialExpressiveTheme(
                colorScheme = base.copy(
                    primary = accent ?: base.primary,
                    background = if (amoled) Color.Black else base.background,
                    surface = if (amoled) Color.Black else base.surface,
                ),
                motionScheme = MotionScheme.expressive(),
                content = content
            )
        }
    }
}
