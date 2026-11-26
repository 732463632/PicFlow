package com.picflow.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat

/**
 * 明 / 暗两套调色板。
 *
 * 2.4 之前是硬编码深色常量；现在把颜色收进 CompositionLocal，
 * 所有页面继续用 `Ink / Surface1 / Accent / TextMain…` 这组名字，
 * 但会根据当前主题自动取明或暗的值，不用逐个页面改。
 */
private data class PicFlowColors(
    val ink: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val accent: Color,
    val accentWarm: Color,
    val textMain: Color,
    val textSub: Color
)

private val DarkColors = PicFlowColors(
    ink = Color(0xFF0B0B0D),
    surface1 = Color(0xFF141418),
    surface2 = Color(0xFF1E1E25),
    surface3 = Color(0xFF272730),
    accent = Color(0xFFFF7A45),
    accentWarm = Color(0xFFFFB03A),
    textMain = Color(0xFFF3F3F6),
    textSub = Color(0xFF8B8B98)
)

private val LightColors = PicFlowColors(
    ink = Color(0xFFF6F6F9),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEFEFF4),
    surface3 = Color(0xFFE2E2EA),
    accent = Color(0xFFF26430),
    accentWarm = Color(0xFFFF9A5C),
    textMain = Color(0xFF17171B),
    textSub = Color(0xFF6E6E79)
)

private val LocalColors = staticCompositionLocalOf { DarkColors }

val Ink: Color @Composable get() = LocalColors.current.ink
val Surface1: Color @Composable get() = LocalColors.current.surface1
val Surface2: Color @Composable get() = LocalColors.current.surface2
val Surface3: Color @Composable get() = LocalColors.current.surface3
val Accent: Color @Composable get() = LocalColors.current.accent
val AccentWarm: Color @Composable get() = LocalColors.current.accentWarm
val TextMain: Color @Composable get() = LocalColors.current.textMain
val TextSub: Color @Composable get() = LocalColors.current.textSub

@Composable
fun PicFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = Color(0xFF1A0E06),
            secondary = colors.accentWarm,
            background = colors.ink,
            onBackground = colors.textMain,
            surface = colors.surface1,
            onSurface = colors.textMain,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.textSub
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = Color.White,
            secondary = colors.accentWarm,
            background = colors.ink,
            onBackground = colors.textMain,
            surface = colors.surface1,
            onSurface = colors.textMain,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.textSub
        )
    }

    // 状态栏/导航栏图标跟随主题（暗色 → 白色图标，亮色 → 深色图标）
    val view = LocalView.current
    SideEffect {
        runCatching {
            val window = findActivity(view.context)?.window ?: return@runCatching
            val controller = WindowInsetsControllerCompat(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            content = content
        )
    }
}

private fun findActivity(c: Context): Activity? {
    var ctx: Context = c
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}