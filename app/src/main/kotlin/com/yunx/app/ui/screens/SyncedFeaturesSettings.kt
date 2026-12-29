package com.yunx.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunx.app.data.network.HttpClients
import com.yunx.app.data.prefs.SettingsRepository
import com.yunx.app.data.update.GitHubMirrorManager
import com.yunx.app.ui.SnackbarController
import com.yunx.app.ui.theme.ThemeController
import com.yunx.app.util.DiagnosticLog
import com.yunx.app.util.LogExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Apple Settings Inset Grouped 风格的增强功能分组：
 * - 统一 52dp+ 最小行高（高于 44pt 触控热区标准）；
 * - 清晰图标 + 标题/副标题 + 右侧状态/开关/披露箭头；
 * - 集成 GitHub 多镜像自动测速与可视化切换面板。
 */
@Composable
internal fun SyncedFeaturesSettings(onEngineClick: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()

    var githubMirror by remember { mutableStateOf(settings.githubMirrorPrefix) }
    var showMirrorDialog by remember { mutableStateOf(false) }
    var showProxyDialog by remember { mutableStateOf(false) }
    var proxyEnabled by remember { mutableStateOf(settings.proxyEnabled) }
    var proxyHost by remember { mutableStateOf(settings.proxyHost) }
    var proxyPort by remember { mutableStateOf(settings.proxyPort.toString()) }
    var noSave by remember { mutableStateOf(settings.quarkNoSaveDownload) }
    var diagnostic by remember { mutableStateOf(settings.diagnosticMode) }

    val activeMirror by GitHubMirrorManager.activeMirror.collectAsState()
    val probeResults by GitHubMirrorManager.probeResults.collectAsState()
    val isProbing by GitHubMirrorManager.isProbing.collectAsState()

    val currentMirrorSummary = remember(githubMirror, activeMirror, probeResults) {
        if (!githubMirror.isNullOrBlank()) {
            "自定义：${githubMirror!!.removePrefix("https://").removePrefix("http://").trimEnd('/')}"
        } else {
            val matched = probeResults.firstOrNull { it.node.prefix.equals(activeMirror, ignoreCase = true) }
            val host = activeMirror.removePrefix("https://").removePrefix("http://").trimEnd('/')
            val latencyText = matched?.latencyMs?.let { " · ${it}ms" } ?: ""
            "自动优选：$host$latencyText"
        }
    }

    val proxySummary = if (proxyEnabled && proxyHost.isNotBlank()) "$proxyHost:$proxyPort" else "直连"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsNavRow(
                icon = Icons.Outlined.Tune,
                title = "下载引擎",
                subtitle = "内置多线程 / Gopeed（支持磁力与 BT）",
                onClick = onEngineClick
            )
            InsetRowDivider()
            SettingsSwitchRow(
                icon = Icons.Outlined.CloudDownload,
                title = "夸克免转存下载",
                subtitle = "优先通过分享凭证直出链接，失败时自动回退转存",
                checked = noSave,
                onCheckedChange = {
                    noSave = it
                    settings.quarkNoSaveDownload = it
                }
            )
            InsetRowDivider()
            SettingsSwitchRow(
                icon = Icons.Outlined.ContentPaste,
                title = "剪贴板自动识别",
                subtitle = "回到应用时自动检测网盘、视频与 GitHub 链接",
                checked = ThemeController.clipboardSuggestEnabled,
                onCheckedChange = { ThemeController.setClipboardSuggestEnabled(context, it) }
            )
            InsetRowDivider()
            SettingsSwitchRow(
                icon = Icons.Outlined.NewReleases,
                title = "接收预发布更新",
                subtitle = "检查更新时包含测试版 Release",
                checked = ThemeController.acceptPrereleaseUpdate,
                onCheckedChange = { ThemeController.setAcceptPrereleaseUpdate(context, it) }
            )
            InsetRowDivider()
            SettingsNavRow(
                icon = Icons.Outlined.Dns,
                title = "GitHub 下载镜像",
                subtitle = currentMirrorSummary,
                onClick = { showMirrorDialog = true }
            )
            InsetRowDivider()
            SettingsNavRow(
                icon = Icons.Outlined.VpnLock,
                title = "网络代理",
                subtitle = proxySummary,
                onClick = { showProxyDialog = true }
            )
            InsetRowDivider()
            SettingsSwitchRow(
                icon = Icons.Outlined.BugReport,
                title = "诊断模式（模块日志）",
                subtitle = "记录关键网络与解析流程，导出时自动脱敏凭证",
                checked = diagnostic,
                onCheckedChange = {
                    diagnostic = it
                    settings.diagnosticMode = it
                    DiagnosticLog.setEnabled(context, it)
                }
            )
            InsetRowDivider()
            SettingsNavRow(
                icon = Icons.Outlined.Share,
                title = "导出诊断日志",
                subtitle = "打包分享诊断日志以便排查问题",
                onClick = {
                    scope.launch {
                        val file = withContext(Dispatchers.IO) { LogExporter.exportDiagnosticZip(context) }
                        if (file != null) {
                            LogExporter.share(context, file)
                        } else {
                            SnackbarController.show("暂无诊断日志，请开启诊断模式后复现问题")
                        }
                    }
                }
            )
        }
    }

    Spacer(Modifier.height(8.dp))

    // GitHub 多镜像测速与自定义设置弹窗
    if (showMirrorDialog) {
        var mirrorInput by remember { mutableStateOf(githubMirror ?: "") }
        AlertDialog(
            onDismissRequest = { showMirrorDialog = false },
            title = {
                Text(
                    text = "GitHub 下载镜像",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "多镜像自动测速",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "留空下方输入框即可启用自动优选，点选节点可立即切换",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    GitHubMirrorManager.selectBestMirror(forceRefresh = true)
                                }
                            },
                            enabled = !isProbing
                        ) {
                            if (isProbing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("测速中")
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("一键测速")
                            }
                        }
                    }

                    // 内置镜像测速列表
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            probeResults.forEachIndexed { index, item ->
                                val isSelected = mirrorInput.isBlank() &&
                                    activeMirror.equals(item.node.prefix, ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            mirrorInput = ""
                                            settings.githubMirrorPrefix = null
                                            githubMirror = null
                                            GitHubMirrorManager.selectMirror(item.node.prefix)
                                            SnackbarController.show("已切换镜像：${item.node.name}")
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val dotColor = when {
                                        item.checkedAtMs == 0L -> MaterialTheme.colorScheme.outline
                                        item.available -> Color(0xFF34C759)
                                        else -> MaterialTheme.colorScheme.error
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.node.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.node.prefix.removePrefix("https://").trimEnd('/'),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    val badgeText = when {
                                        item.checkedAtMs == 0L -> if (isSelected) "当前" else "待测"
                                        item.available && item.latencyMs != null -> "${item.latencyMs}ms"
                                        else -> "不可用"
                                    }
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = when {
                                            item.checkedAtMs > 0L && !item.available -> MaterialTheme.colorScheme.error
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                if (index < probeResults.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 30.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = mirrorInput,
                        onValueChange = { mirrorInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("自定义镜像前缀 URL（可选）") },
                        placeholder = { Text("留空则自动使用上方测速最优节点") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        singleLine = true
                    )

                    if (mirrorInput.isNotBlank()) {
                        TextButton(onClick = { mirrorInput = "" }) {
                            Text("清空并恢复自动优选")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val raw = mirrorInput.trim()
                        if (raw.isBlank()) {
                            settings.githubMirrorPrefix = null
                            githubMirror = null
                            showMirrorDialog = false
                            SnackbarController.show("已启用 GitHub 多镜像自动优选")
                        } else {
                            val normalized = GitHubMirrorManager.normalizePrefix(raw)
                            if (normalized == null) {
                                SnackbarController.show("镜像前缀需以 http:// 或 https:// 开头")
                            } else {
                                settings.githubMirrorPrefix = normalized
                                githubMirror = normalized
                                showMirrorDialog = false
                                SnackbarController.show("自定义 GitHub 镜像已保存")
                            }
                        }
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showMirrorDialog = false }) { Text("关闭") }
            }
        )
    }

    // 网络代理设置弹窗（HTTP 代理；未启用时直连）
    if (showProxyDialog) {
        var tempEnabled by remember { mutableStateOf(proxyEnabled) }
        var tempHost by remember { mutableStateOf(proxyHost) }
        var tempPort by remember { mutableStateOf(proxyPort) }
        AlertDialog(
            onDismissRequest = { showProxyDialog = false },
            title = { Text("网络代理", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "启用 HTTP 代理",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = tempEnabled, onCheckedChange = { tempEnabled = it })
                    }
                    OutlinedTextField(
                        value = tempHost,
                        onValueChange = { tempHost = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("代理主机地址（如 127.0.0.1）") },
                        singleLine = true,
                        enabled = tempEnabled
                    )
                    OutlinedTextField(
                        value = tempPort,
                        onValueChange = { tempPort = it.filter(Char::isDigit).take(5) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("代理端口（如 7890）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        enabled = tempEnabled
                    )
                    Text(
                        text = "代理用于加速 GitHub 等海外资源；未启用时所有请求直连。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (tempEnabled) {
                            val host = tempHost.trim()
                            val port = tempPort.toIntOrNull()
                            when {
                                host.isBlank() ->
                                    SnackbarController.show("请填写代理主机地址")
                                port == null || port !in 1..65535 ->
                                    SnackbarController.show("代理端口需为 1-65535 之间的数字")
                                else -> {
                                    settings.proxyEnabled = true
                                    settings.proxyHost = host
                                    settings.proxyPort = port
                                    HttpClients.setProxy(host, port)
                                    proxyEnabled = true
                                    proxyHost = host
                                    proxyPort = port.toString()
                                    showProxyDialog = false
                                    SnackbarController.show("代理已启用：$host:$port")
                                }
                            }
                        } else {
                            settings.proxyEnabled = false
                            HttpClients.setProxy(null, 0)
                            proxyEnabled = false
                            showProxyDialog = false
                            SnackbarController.show("已关闭代理，恢复直连")
                        }
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showProxyDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InsetRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 52.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}
