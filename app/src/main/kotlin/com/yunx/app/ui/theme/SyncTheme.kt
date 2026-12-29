package com.yunx.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Apple HIG 风格分组卡片与同心圆角体系：
 * - 独立卡片 / 分组外边缘采用 16.dp 圆角，行间仅保留 2.dp 精致衔接圆角与 2.dp 间隔，
 *   呈现 iOS Inset Grouped 的整洁视觉节奏。
 */
internal enum class ListGroupPos { FIRST, MIDDLE, LAST, SINGLE }

internal val ListGroupGap = 2.dp

internal fun listGroupShape(pos: ListGroupPos): RoundedCornerShape {
    val top = if (pos == ListGroupPos.FIRST || pos == ListGroupPos.SINGLE) 16.dp else 3.dp
    val bottom = if (pos == ListGroupPos.LAST || pos == ListGroupPos.SINGLE) 16.dp else 3.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}

internal fun listGroupShape(index: Int, count: Int) = listGroupShape(when {
    count <= 1 -> ListGroupPos.SINGLE
    index == 0 -> ListGroupPos.FIRST
    index == count - 1 -> ListGroupPos.LAST
    else -> ListGroupPos.MIDDLE
})

/** 全局同心圆角刻度（对应 Apple HIG 10 / 14 / 20 / 26 dp 阶梯） */
internal val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal val AppMotionScheme = MotionScheme.standard()
