package com.yunx.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunx.app.data.download.MagnetLink
import com.yunx.app.data.network.CustomParserEngine
import com.yunx.app.data.network.GitHubLinkParser
import com.yunx.app.data.network.ShareLinkParser
import com.yunx.app.data.network.video.VideoLinkParser
import com.yunx.app.ui.theme.LiquidGlassVariant
import com.yunx.app.ui.theme.LocalAccessibilityVisual
import com.yunx.app.ui.theme.liquidGlassSurface

/**
 * 剪贴板灵动解析胶囊（星辰助手标志性交互组件）。
 *
 * 遵循 Apple HIG：
 * - 位于浮动功能层，采用 Regular Liquid Glass 材质；
 * - 单一彩色主按钮（「立即解析」），其余元素单色克制；
 * - 关闭按钮满足 44dp 触控热区标准；
 * - 响应无障碍「减少动态效果」。
 */
data class DetectedClipboardLink(
    val rawText: String,
    val badge: String,
    val preview: String
)

object ClipboardLinkDetector {
    fun detect(raw: String?, customRulesJson: String? = null): DetectedClipboardLink? {
        val text = raw?.trim().orEmpty()
        if (text.length < 8 || text.length > 2000) return null

        ShareLinkParser.parse(text)?.let { share ->
            return DetectedClipboardLink(text, share.platform.displayName, text.lineSequence().first().take(80))
        }
        VideoLinkParser.parse(text)?.let { video ->
            return DetectedClipboardLink(text, video.platform.displayName, video.url)
        }
        if (GitHubLinkParser.parse(text) != null) {
            return DetectedClipboardLink(text, "GitHub", text.lineSequence().first().take(80))
        }
        if (MagnetLink.isMagnet(text)) {
            return DetectedClipboardLink(text, "磁力链接", MagnetLink.displayName(text))
        }
        if (MagnetLink.isEd2k(text)) {
            return DetectedClipboardLink(text, "电驴 ed2k", MagnetLink.ed2kDisplayName(text))
        }
        val customRules = CustomParserEngine.parseRules(customRulesJson)
        CustomParserEngine.match(text, customRules)?.let { ext ->
            return DetectedClipboardLink(text, ext.driveName, ext.url)
        }
        return null
    }
}

@Composable
fun ClipboardSmartCapsule(
    detected: DetectedClipboardLink?,
    onResolve: (DetectedClipboardLink) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalAccessibilityVisual.current.reduceMotion
    val animMs = if (reduceMotion) 0 else 240

    AnimatedVisibility(
        visible = detected != null,
        enter = fadeIn(tween(animMs)) + slideInVertically(tween(animMs)) { it / 2 },
        exit = fadeOut(tween(animMs)) + slideOutVertically(tween(animMs)) { it / 2 },
        modifier = modifier
    ) {
        val item = detected ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(24.dp),
                    variant = LiquidGlassVariant.Regular,
                    elevation = 10.dp
                )
                .heightIn(min = 56.dp)
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "检测到 ${item.badge} 链接",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = { onResolve(item) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 38.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "立即解析",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "忽略剪贴板链接",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
