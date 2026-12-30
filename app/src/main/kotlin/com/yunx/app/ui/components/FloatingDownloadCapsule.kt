package com.yunx.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunx.app.ui.theme.LiquidGlassVariant
import com.yunx.app.ui.theme.LocalAccessibilityVisual
import com.yunx.app.ui.theme.liquidGlassSurface

/**
 * 全局浮动迷你下载进度胶囊（Liquid Glass 功能层）。
 *
 * 当用户在解析/网盘/设置页浏览且后台存在活跃下载任务时，以低打扰胶囊实时反馈下载进度与速率，
 * 轻点即直达下载页。
 */
@Composable
fun FloatingDownloadCapsule(
    activeCount: Int,
    totalSpeedBytesPerSec: Long,
    overallProgress: Float?,
    primaryFileName: String,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalAccessibilityVisual.current.reduceMotion
    val animMs = if (reduceMotion) 0 else 200

    AnimatedVisibility(
        visible = activeCount > 0,
        enter = fadeIn(tween(animMs)),
        exit = fadeOut(tween(animMs)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(20.dp),
                    variant = LiquidGlassVariant.Regular,
                    elevation = 6.dp
                )
                .clickable(onClick = onOpenDownloads)
                .heightIn(min = 50.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Downloading,
                contentDescription = "正在下载",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeCount == 1) primaryFileName else "$activeCount 个任务正在下载",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatSpeedLabel(totalSpeedBytesPerSec),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (overallProgress != null) {
                    LinearProgressIndicator(
                        progress = { overallProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "查看下载列表",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun formatSpeedLabel(bytesPerSec: Long): String = when {
    bytesPerSec <= 0L -> "准备中"
    bytesPerSec < 1024L -> "${bytesPerSec} B/s"
    bytesPerSec < 1024L * 1024L -> String.format("%.1f KB/s", bytesPerSec / 1024.0)
    else -> String.format("%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
}
