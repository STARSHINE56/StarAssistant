package com.yunx.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.yunx.app.ui.theme.backgroundDark
import com.yunx.app.ui.theme.backgroundLight
import com.yunx.app.ui.theme.errorDark
import com.yunx.app.ui.theme.errorLight
import com.yunx.app.ui.theme.onBackgroundDark
import com.yunx.app.ui.theme.onBackgroundLight
import com.yunx.app.ui.theme.onErrorDark
import com.yunx.app.ui.theme.onErrorLight
import com.yunx.app.ui.theme.onPrimaryDark
import com.yunx.app.ui.theme.onPrimaryLight
import com.yunx.app.ui.theme.onSurfaceDark
import com.yunx.app.ui.theme.onSurfaceLight
import com.yunx.app.ui.theme.onSurfaceVariantDark
import com.yunx.app.ui.theme.onSurfaceVariantLight
import com.yunx.app.ui.theme.primaryDark
import com.yunx.app.ui.theme.primaryLight
import com.yunx.app.ui.theme.surfaceContainerLowDark
import com.yunx.app.ui.theme.surfaceContainerLowLight
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 校验 Apple HIG 浅色/深色默认配色方案的核心文本与按钮对比度（WCAG AA >= 4.5:1）。
 */
class AppleThemeContrastTest {

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val high = maxOf(fg.luminance(), bg.luminance())
        val low = minOf(fg.luminance(), bg.luminance())
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test
    fun lightThemeMeetsWcagAaContrastFloor() {
        val pairs = listOf(
            "onPrimary / primary" to (onPrimaryLight to primaryLight),
            "onError / error" to (onErrorLight to errorLight),
            "onBackground / background" to (onBackgroundLight to backgroundLight),
            "onSurface / card" to (onSurfaceLight to surfaceContainerLowLight),
            "onSurfaceVariant / background" to (onSurfaceVariantLight to backgroundLight),
            "onSurfaceVariant / card" to (onSurfaceVariantLight to surfaceContainerLowLight),
            "primary / card" to (primaryLight to surfaceContainerLowLight)
        )
        pairs.forEach { (name, pair) ->
            val ratio = contrastRatio(pair.first, pair.second)
            assertTrue("浅色模式 $name 对比度不足 ($ratio < 4.5)", ratio >= 4.5f)
        }
    }

    @Test
    fun darkThemeMeetsWcagAaContrastFloor() {
        val pairs = listOf(
            "onPrimary / primary" to (onPrimaryDark to primaryDark),
            "onError / error" to (onErrorDark to errorDark),
            "onBackground / background" to (onBackgroundDark to backgroundDark),
            "onSurface / card" to (onSurfaceDark to surfaceContainerLowDark),
            "onSurfaceVariant / background" to (onSurfaceVariantDark to backgroundDark),
            "onSurfaceVariant / card" to (onSurfaceVariantDark to surfaceContainerLowDark),
            "primary / card" to (primaryDark to surfaceContainerLowDark)
        )
        pairs.forEach { (name, pair) ->
            val ratio = contrastRatio(pair.first, pair.second)
            assertTrue("深色模式 $name 对比度不足 ($ratio < 4.5)", ratio >= 4.5f)
        }
    }
}
