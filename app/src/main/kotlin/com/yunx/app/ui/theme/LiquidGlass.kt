package com.yunx.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yunx.app.data.prefs.SettingsRepository
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Apple HIG Liquid Glass 两层材质系统（Jetpack Compose 跨平台适配实现）。
 *
 * 严格遵循两层纪律：
 * - 内容层（列表、卡片、正文背景）保持纯色或标准 Surface，不使用玻璃材质；
 * - 浮动功能层（底栏、侧边栏、灵动解析胶囊、浮动迷你下载条、媒体浮层控件）使用 Liquid Glass；
 * - 完整响应无障碍设置（降低透明度 → 自动切换为不透明高对比基底；减少动态效果 → 关闭弹性过渡）。
 */
enum class LiquidGlassVariant {
    /** 常规高可读性玻璃：用于底栏、侧边栏、胶囊与弹窗浮层 */
    Regular,
    /** 高透玻璃：仅用于视频/图片等富媒体上方的浮动控制层 */
    Clear
}

data class AccessibilityVisualConfig(
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false
)


object VisualAccessibilityState {
    var reduceTransparency by mutableStateOf(false)
        private set
    var reduceMotion by mutableStateOf(false)
        private set
    var clipboardCapsuleEnabled by mutableStateOf(true)
        private set

    fun syncFrom(settings: SettingsRepository) {
        reduceTransparency = settings.reduceTransparency
        reduceMotion = settings.reduceMotion
        clipboardCapsuleEnabled = settings.clipboardCapsuleEnabled
    }

    fun updateReduceTransparency(settings: SettingsRepository, enabled: Boolean) {
        settings.reduceTransparency = enabled
        reduceTransparency = enabled
    }

    fun updateReduceMotion(settings: SettingsRepository, enabled: Boolean) {
        settings.reduceMotion = enabled
        reduceMotion = enabled
    }

    fun updateClipboardCapsule(settings: SettingsRepository, enabled: Boolean) {
        settings.clipboardCapsuleEnabled = enabled
        clipboardCapsuleEnabled = enabled
    }
}

val LocalAccessibilityVisual = compositionLocalOf { AccessibilityVisualConfig() }

@Composable
fun ProvideAccessibilityVisual(
    reduceTransparency: Boolean,
    reduceMotion: Boolean,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalAccessibilityVisual provides AccessibilityVisualConfig(
            reduceTransparency = reduceTransparency,
            reduceMotion = reduceMotion
        ),
        content = content
    )
}

/**
 * 为浮动功能层应用 Liquid Glass 材质（半透明基底 + 顶部高光细线 + 边界细描边 + 柔和投影）。
 * 当无障碍「降低透明度」开启时，自动回退至不透明 `--bg-elevated` 基底以保障可读性。
 */
fun Modifier.liquidGlassSurface(
    shape: Shape = RoundedCornerShape(22.dp),
    variant: LiquidGlassVariant = LiquidGlassVariant.Regular,
    dimBrightMedia: Boolean = false,
    elevation: Dp = 8.dp
): Modifier = composed {
    val a11y = LocalAccessibilityVisual.current
    val dark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme

    if (a11y.reduceTransparency) {
        val solidBg = if (dark) Color(0xFF1C1C1E) else Color(0xFFF7F7FA)
        val solidBorder = scheme.outlineVariant.copy(alpha = 0.85f)
        this
            .shadow(elevation = elevation / 2, shape = shape, clip = false)
            .clip(shape)
            .background(solidBg)
            .border(width = 1.dp, color = solidBorder, shape = shape)
    } else {
        val fillColor = when (variant) {
            LiquidGlassVariant.Regular -> if (dark) Color(0xCC1E1E22) else Color(0xCCFFFFFF)
            LiquidGlassVariant.Clear -> if (dimBrightMedia) {
                // Apple HIG 规范：亮色媒体上的 Clear Glass 叠加约 35% 暗色遮罩
                Color(0x59000000)
            } else if (dark) {
                Color(0x661C1C1E)
            } else {
                Color(0x66FFFFFF)
            }
        }
        val borderColor = if (dark) Color(0x26FFFFFF) else Color(0x99FFFFFF)
        val topHighlight = if (dark) Color(0x24FFFFFF) else Color(0xB3FFFFFF)

        this
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.14f),
                clip = false
            )
            .clip(shape)
            .background(fillColor)
            .border(width = 0.75.dp, color = borderColor, shape = shape)
            .drawWithContent {
                drawContent()
                // 顶部微高光棱线，模拟玻璃边缘折射
                drawLine(
                    color = topHighlight,
                    start = Offset(x = size.width * 0.08f, y = 0.75f),
                    end = Offset(x = size.width * 0.92f, y = 0.75f),
                    strokeWidth = 1.2f
                )
            }
    }
}

/**
 * 滚动边缘柔光渐变带（Scroll Edge Effect）：
 * 放置在浮动底栏上方，让滚动内容与浮动功能层平滑过渡而非生硬碰撞。
 */
@Composable
fun ScrollEdgeFade(
    modifier: Modifier = Modifier,
    height: Dp = 18.dp
) {
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, bg.copy(alpha = 0.88f))
                )
            )
    )
}
