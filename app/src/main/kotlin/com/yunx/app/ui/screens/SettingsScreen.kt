package com.yunx.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.yunx.app.ui.theme.ThemeController
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.xingchen.assistant.R
import com.yunx.app.data.backup.AuthBackupManager
import com.yunx.app.data.backup.AuthCrypto
import com.yunx.app.data.backup.WebDavClient
import com.yunx.app.data.download.DownloadDebugLog
import com.yunx.app.data.download.DownloadPlatform
import com.yunx.app.data.download.DownloadSaver
import com.yunx.app.data.prefs.SettingsRepository
import com.yunx.app.ui.SnackbarController
import com.yunx.app.util.LogExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 可选的下载线程数档位（最高 512） */
private val threadOptions = listOf(
    1, 2, 4, 8, 16, 32, 64, 128, 256, 512
)

/** 按平台下载线程数设置项 */
private data class ThreadPlatform(
    val platform: String,
    val label: String
)

/**
 * 设置页：下载、外观、官网、日志和网盘认证。
 * 已移除长按调试菜单及设置页内的更新弹窗。
 */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    scrollBehavior: TopAppBarScrollBehavior,
    onThemeClick: () -> Unit,
    onAboutClick: () -> Unit,
    backupManager: AuthBackupManager,
    onGopeedClick: () -> Unit = {},

    /** 打开「链接唤起」页（深链接注册项的逐个开关） */
    onLinkOpenClick: () -> Unit = {},

    /** 打开「多账号下载」页（两个实验性开关：多账号轮流取链 / 单文件多源分片） */
    onMultiAccountDownloadClick: () -> Unit = {},
    onConcurrencyChanged: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    // 保留此参数以兼容 MainScreen 中现有的调用。
    onDownloadUpdateApk: (url: String, fileName: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val appName = stringResource(R.string.app_name)
    val mobileCloudName = stringResource(
        R.string.platform_mobile_cloud
    )

    val threadPlatforms = remember(mobileCloudName) {
        listOf(
            ThreadPlatform(
                DownloadPlatform.QUARK,
                "夸克网盘"
            ),
            ThreadPlatform(
                DownloadPlatform.UC,
                "UC 网盘"
            ),
            ThreadPlatform(
                DownloadPlatform.XUNLEI,
                "迅雷网盘"
            ),
            ThreadPlatform(
                DownloadPlatform.BAIDU,
                "百度网盘"
            ),
            ThreadPlatform(
                DownloadPlatform.C139,
                mobileCloudName
            ),
            ThreadPlatform(
                DownloadPlatform.PAN123,
                "123 云盘"
            ),
            ThreadPlatform(DownloadPlatform.PAN115, "115 网盘"),
            ThreadPlatform(DownloadPlatform.GUANGYA, "光鸭云盘"),
            ThreadPlatform(DownloadPlatform.ILANZOU, "蓝奏云优享版"),
            ThreadPlatform(DownloadPlatform.LANZOU, "蓝奏云"),
            ThreadPlatform(DownloadPlatform.GITHUB, "GitHub")
        )
    }

    var showThreadsDialog by remember {
        mutableStateOf(false)
    }
    var showLogDialog by remember {
        mutableStateOf(false)
    }
    var showExportAuthDialog by remember {
        mutableStateOf(false)
    }
    var pendingImportContent by remember {
        mutableStateOf<String?>(null)
    }
    var showImportAuthDialog by remember {
        mutableStateOf(false)
    }
    var isExporting by remember {
        mutableStateOf(false)
    }
    var isImporting by remember {
        mutableStateOf(false)
    }
    var selectedThreadPlatform by remember(threadPlatforms) {
        mutableStateOf(threadPlatforms.first())
    }
    var showPlatformThreadDialog by remember {
        mutableStateOf(false)
    }

    val settingsRepo = remember {
        SettingsRepository(context)
    }

    // 下载调试开关：开启后下载页长按任务可看「调试信息」；关闭会清空日志，故需二次确认
    var downloadDebugOn by remember { mutableStateOf(settingsRepo.downloadDebug) }
    var showDisableDownloadDebugConfirm by remember { mutableStateOf(false) }
    // 全量 SHA-256 校验开关：默认关，开启后保存文件时顺带算整文件摘要写进调试日志
    var fullShaOn by remember { mutableStateOf(settingsRepo.fullFileSha256) }

    var downloadDirUri by remember {
        mutableStateOf(settingsRepo.downloadDirUri)
    }
    var maxConcurrent by remember {
        mutableStateOf(settingsRepo.maxConcurrentDownloads)
    }
    var speedLimitBps by remember {
        mutableStateOf(settingsRepo.downloadSpeedLimit)
    }
    var retryCount by remember {
        mutableStateOf(settingsRepo.downloadRetryCount)
    }
    var showConcurrencyDialog by remember {
        mutableStateOf(false)
    }
    var showSpeedDialog by remember {
        mutableStateOf(false)
    }
    var showRetryDialog by remember {
        mutableStateOf(false)
    }
    var wifiOnly by remember {
        mutableStateOf(settingsRepo.wifiOnlyDownload)
    }
    var keepLocked by remember {
        mutableStateOf(settingsRepo.keepDownloadWhenLocked)
    }
    var showSpeed by remember {
        mutableStateOf(settingsRepo.notificationShowSpeed)
    }
    var detailedNaming by remember {
        mutableStateOf(settingsRepo.mediaNamingDetailed)
    }
    var batchFolder by remember {
        mutableStateOf(settingsRepo.batchDownloadFolderEnabled)
    }
    var baiduDownloadMode by remember {
        mutableStateOf(settingsRepo.baiduDownloadMode)
    }
    var baiduP2pWorkers by remember {
        mutableStateOf(settingsRepo.baiduP2pWorkers)
    }
    var baiduP2pSlowSeconds by remember {
        mutableStateOf(settingsRepo.baiduP2pSlowSeconds)
    }
    var baiduP2pSlowKbps by remember {
        mutableStateOf(settingsRepo.baiduP2pSlowKbps)
    }
    var baiduP2pMinRemainKb by remember {
        mutableStateOf(settingsRepo.baiduP2pMinRemainKb)
    }
    var showBaiduP2pDialog by remember {
        mutableStateOf(false)
    }
    var autoCheckUpdateOn by remember {
        mutableStateOf(settingsRepo.autoCheckUpdate)
    }
    var showWebDavConfigDialog by remember {
        mutableStateOf(false)
    }
    var showWebDavBackupDialog by remember {
        mutableStateOf(false)
    }

    // WebDAV 长操作（测试连接/上传/下载）的遮罩文案：null = 空闲
    var webDavBusyText by remember {
        mutableStateOf<String?>(null)
    }
    var showBatteryDialog by remember {
        mutableStateOf(false)
    }

    // Android 13+ 通知权限
    val notifyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showSpeed = true
            settingsRepo.notificationShowSpeed = true
        }
    }

    // 下载目录选择器
    val dirLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION

            runCatching {
                context.contentResolver
                    .takePersistableUriPermission(uri, flags)
            }

            settingsRepo.downloadDirUri = uri.toString()
            downloadDirUri = uri.toString()
            SnackbarController.show("下载保存目录已更新")
        }
    }
    // 导入认证信息文件选择器：选择后先判断是否加密备份，加密则弹密码框
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isImporting = true

                try {
                    val text = runCatching {
                        context.contentResolver
                            .openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                    }.getOrNull()

                    if (text == null) {
                        SnackbarController.show("读取文件失败")
                        return@launch
                    }

                    if (AuthCrypto.isEncrypted(text)) {
                        pendingImportContent = text
                        showImportAuthDialog = true
                    } else {
                        val count = runCatching {
                            withContext(Dispatchers.IO) {
                                backupManager.importJson(text, context)
                            }
                        }.getOrElse { e ->
                            SnackbarController.show(
                                "导入失败：${e.message}"
                            )
                            return@launch
                        }

                        SnackbarController.show(
                            "已恢复 $count 个平台的认证信息"
                        )
                    }
                } finally {
                    isImporting = false
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(
                scrollBehavior.nestedScrollConnection
            )
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        SectionLabel("下载")
        SyncedFeaturesSettings(onGopeedClick)

        // 多账号下载（实验性）：只做入口，两个开关在独立页面里改（开启前有二次风险确认）
        SettingsItem(
            icon = Icons.Outlined.SwitchAccount,
            title = "多账号下载",
            description = "实验性：同一网盘多个账号轮流取链 / 单文件多源提速",
            onClick = onMultiAccountDownloadClick
        )

        Spacer(modifier = Modifier.height(6.dp))

        // 链接唤起：点网盘/视频分享链接直接进来解析，可按平台逐个开关
        SettingsItem(
            icon = Icons.Outlined.Link,
            title = "网盘链接一键唤起",
            description = "点分享链接（或分享给星辰助手）直接进来解析；可按平台逐个开关",
            onClick = onLinkOpenClick
        )

        Spacer(modifier = Modifier.height(24.dp))

        SectionLabel("调试")

        // 下载调试：开启后按下载任务记录事件流，下载页长按任务可进「调试信息」页
        SettingsItem(
            icon = Icons.Outlined.BugReport,
            title = "下载调试",
            description = if (downloadDebugOn) {
                "已在记录：下载页长按任务 → 调试信息（关闭会清空日志）"
            } else {
                "关闭：不记录下载调试日志"
            },
            onClick = {
                if (!downloadDebugOn) {
                    downloadDebugOn = true
                    ThemeController.setDownloadDebug(context, true)
                    DownloadDebugLog.setEnabled(true)
                    SnackbarController.show("下载调试已开启")
                } else {
                    // 关闭会清空全部调试日志：先二次确认再真正关闭
                    showDisableDownloadDebugConfirm = true
                }
            },
            trailing = {
                Switch(
                    checked = downloadDebugOn,
                    onCheckedChange = null
                )
            }
        )

        // 全量 SHA-256 只在「下载调试」开启时才有意义（摘要只写进调试日志），调试关着时整行隐藏
        if (downloadDebugOn) {
            Spacer(modifier = Modifier.height(6.dp))

            SettingsItem(
                icon = Icons.Outlined.Fingerprint,
                title = "全量 SHA-256",
                description = if (fullShaOn) {
                    "已开启：保存后记录整文件 SHA-256（写入调试日志）"
                } else {
                    "关闭：不算整文件摘要（默认，省 CPU）"
                },
                onClick = {
                    fullShaOn = !fullShaOn
                    settingsRepo.fullFileSha256 = fullShaOn
                    SnackbarController.show(
                        if (fullShaOn) "已开启全量 SHA-256 校验" else "已关闭全量 SHA-256 校验"
                    )
                },
                trailing = {
                    Switch(
                        checked = fullShaOn,
                        onCheckedChange = null
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsItem(
            icon = Icons.Outlined.Tune,
            title = "下载线程数",
            description = "按网盘设置并发上限；内置引擎自动调速，资源安全上限 128",
            onClick = {
                showThreadsDialog = true
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.FolderOpen,
            title = "下载保存目录",
            description = downloadDirUri?.let {
                "已自定义：${DownloadSaver.safDirDisplay(it)}"
            } ?: "系统默认 Download（点击自定义）",
            onClick = {
                dirLauncher.launch(null)
            },
            trailing = if (downloadDirUri != null) {
                {
                    TextButton(
                        onClick = {
                            downloadDirUri = null
                            settingsRepo.downloadDirUri = null
                            SnackbarController.show(
                                "已恢复默认下载目录"
                            )
                        },
                        modifier = Modifier.padding(
                            start = 8.dp
                        )
                    ) {
                        Text(
                            text = "恢复默认",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            } else {
                null
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Layers,
            title = "最大同时下载任务数",
            description = "同时下载 $maxConcurrent 个任务（限制后台并发，避免占满带宽）",
            onClick = {
                showConcurrencyDialog = true
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Speed,
            title = "下载速度限制",
            description = speedLimitText(speedLimitBps),
            onClick = {
                showSpeedDialog = true
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Refresh,
            title = "失败自动重试",
            description = if (retryCount == 0) {
                "失败后不自动重试"
            } else {
                "失败后自动重试 $retryCount 次（断点续传）"
            },
            onClick = {
                showRetryDialog = true
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Wifi,
            title = "仅 Wi-Fi 下载",
            description = if (wifiOnly) {
                "仅连接 Wi-Fi 时下载；切换到移动网络会等待 Wi-Fi，恢复后自动续传"
            } else {
                "Wi-Fi 和移动网络均可下载"
            },
            onClick = {
                wifiOnly = !wifiOnly
                settingsRepo.wifiOnlyDownload = wifiOnly
            },
            trailing = {
                Switch(
                    checked = wifiOnly,
                    onCheckedChange = null
                )
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Layers,
            title = "百度网盘",
            description = if (baiduDownloadMode == SettingsRepository.BAIDU_DOWNLOAD_MODE_P2P) {
                "P2P（只下载、不上传）· $baiduP2pWorkers 线程 · " +
                    "持续 $baiduP2pSlowSeconds 秒低于 $baiduP2pSlowKbps KiB/s 时切换节点"
            } else {
                "CDN / HTTP 直链（默认，兼容性最好）· 可切换 P2P 并调整线程/低速阈值"
            },
            onClick = { showBaiduP2pDialog = true }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Power,
            title = "锁屏后保持下载",
            description = "开启后下载时获取 WakeLock 维持网络，并可加入「忽略电池优化」白名单",
            onClick = {
                keepLocked = !keepLocked
                settingsRepo.keepDownloadWhenLocked = keepLocked

                if (keepLocked) {
                    val pm = context.getSystemService(
                        Context.POWER_SERVICE
                    ) as? PowerManager

                    if (
                        pm?.isIgnoringBatteryOptimizations(
                            context.packageName
                        ) != true
                    ) {
                        showBatteryDialog = true
                    }
                }
            },
            trailing = {
                Switch(
                    checked = keepLocked,
                    onCheckedChange = null
                )
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Layers,
            title = "批量下载新建文件夹",
            description = if (batchFolder) {
                "多文件按作品标题新建文件夹，下载页归为一个文件夹组"
            } else {
                "多文件直接保存到默认下载目录，不新建文件夹"
            },
            onClick = {
                batchFolder = !batchFolder
                settingsRepo.batchDownloadFolderEnabled = batchFolder
            },
            trailing = {
                Switch(
                    checked = batchFolder,
                    onCheckedChange = null
                )
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Article,
            title = "详细文件命名",
            description = "文件名形如「平台_作者(@ID)_标题_时间_类型_序号」，便于归档检索；关闭则沿用各平台原名",
            onClick = {
                detailedNaming = !detailedNaming
                settingsRepo.mediaNamingDetailed = detailedNaming
            },
            trailing = {
                Switch(
                    checked = detailedNaming,
                    onCheckedChange = null
                )
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Notifications,
            title = "通知栏下载进度",
            description = when {
                Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED ->
                    "未授予通知权限，下载通知将不可见（点击申请）"

                showSpeed ->
                    "完整通知：进度条 + 下载速度"

                else ->
                    "仅显示通知（隐藏下载速度）"
            },
            onClick = {
                if (
                    Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifyPermLauncher.launch(
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                } else {
                    showSpeed = !showSpeed
                    settingsRepo.notificationShowSpeed = showSpeed
                }
            },
            trailing = {
                Switch(
                    checked = showSpeed,
                    onCheckedChange = null
                )
            }
        )

        Spacer(modifier = Modifier.height(24.dp))

        SectionLabel("外观")

        SettingsItem(
            icon = Icons.Outlined.Palette,
            title = "主题与外观",
            description = "主题色、动态色彩与深色模式",
            onClick = onThemeClick
        )

        Spacer(modifier = Modifier.height(24.dp))

        SectionLabel("通用")
        SettingsItem(
            icon = Icons.Outlined.Image,
            title = "列表缩略图",
            description = if (ThemeController.cloudThumbnails) {
                "图片文件在列表里显示小图（需要向网盘取图，会多花一点流量）"
            } else {
                "已关闭，列表只显示文件图标（不发取图请求）"
            },
            onClick = {
                ThemeController.setCloudThumbnails(context, !ThemeController.cloudThumbnails)
            },
            trailing = {
                Switch(checked = ThemeController.cloudThumbnails, onCheckedChange = null)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.SystemUpdate,
            title = "检查更新",
            description = "检查是否有新版本",
            onClick = onCheckUpdate
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.SystemUpdate,
            title = "启动时自动检查更新",
            description = "关闭后启动不再请求更新信息；上面的「检查更新」仍可手动查",
            onClick = {
                val next = !settingsRepo.autoCheckUpdate
                settingsRepo.autoCheckUpdate = next
                autoCheckUpdateOn = next
            },
            trailing = {
                Switch(
                    checked = autoCheckUpdateOn,
                    onCheckedChange = null
                )
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Article,
            title = "导出日志",
            description = "导出崩溃日志与应用信息，便于排查问题",
            onClick = {
                showLogDialog = true
            }
        )

        Spacer(modifier = Modifier.height(24.dp))

        SectionLabel("认证备份")
        SettingsItem(
            icon = Icons.Outlined.Backup,
            title = "导出认证信息",
            description = "使用至少 8 位口令加密网盘与视频平台的 Cookie/JWT 后导出",
            onClick = { showExportAuthDialog = true }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Restore,
            title = "导入认证信息",
            description = "选择加密或明文的认证备份文件，恢复网盘与视频平台登录",
            onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Tune,
            title = "WebDAV 配置",
            description = if (settingsRepo.isWebDavConfigured) {
                "已配置：${settingsRepo.webDavUrl}"
            } else {
                "填自己的 WebDAV 地址与账号，把认证备份同步到自己的服务器"
            },
            onClick = { showWebDavConfigDialog = true }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Backup,
            title = "备份到 WebDAV",
            description = "导出口令加密的认证备份并上传，覆盖同名文件",
            onClick = {
                if (settingsRepo.isWebDavConfigured) {
                    showWebDavBackupDialog = true
                } else {
                    showWebDavConfigDialog = true
                }
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingsItem(
            icon = Icons.Outlined.Restore,
            title = "从 WebDAV 恢复",
            description = "取回 WebDAV 上的备份；加密备份会再问一次口令",
            onClick = {
                if (!settingsRepo.isWebDavConfigured) {
                    showWebDavConfigDialog = true
                } else {
                    webDavBusyText = "正在从 WebDAV 取回备份…"

                    scope.launch {
                        try {
                            val client = WebDavClient(
                                settingsRepo.webDavUrl,
                                settingsRepo.webDavUser,
                                settingsRepo.webDavPassword
                            )

                            val text = withContext(Dispatchers.IO) {
                                client.download(SettingsRepository.WEBDAV_BACKUP_FILE)
                            }

                            when {
                                text == null -> SnackbarController.show("WebDAV 上还没有备份文件")
                                AuthCrypto.isEncrypted(text) -> {
                                    // 加密备份：交给已有的口令弹窗走正常导入流程
                                    pendingImportContent = text
                                    showImportAuthDialog = true
                                }

                                else -> {
                                    val count = withContext(Dispatchers.IO) {
                                        backupManager.importJson(text, context)
                                    }

                                    SnackbarController.show(
                                        "已从 WebDAV 恢复 $count 个平台的认证信息"
                                    )
                                }
                            }
                        } catch (e: Exception) {
                            SnackbarController.show(
                                "从 WebDAV 恢复失败：${e.message}"
                            )
                        } finally {
                            webDavBusyText = null
                        }
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(24.dp))

        SectionLabel("链接唤起")
        SettingsItem(
            icon = Icons.Outlined.Link,
            title = "网盘链接一键唤起",
            description = "点分享链接（或分享到星辰助手）直接进来解析；可按平台逐个开关",
            onClick = onLinkOpenClick
        )

        Spacer(modifier = Modifier.height(24.dp))

        SectionLabel("关于")

        SettingsItem(
            icon = Icons.Outlined.Info,
            title = stringResource(
                R.string.settings_about_app,
                appName
            ),
            description = "版本信息、支持平台与技术说明",
            onClick = onAboutClick
        )
    }

    // 导出日志方式选择弹窗
    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = {
                showLogDialog = false
            },
            title = {
                Text("导出日志")
            },
            text = {
                Column {
                    Text(
                        text = "选择日志导出方式：",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(
                        modifier = Modifier.height(8.dp)
                    )

                    TextButton(
                        onClick = {
                            showLogDialog = false

                            scope.launch {
                                val file = withContext(
                                    Dispatchers.IO
                                ) {
                                    LogExporter.export(context)
                                }

                                if (
                                    file != null &&
                                    LogExporter.share(context, file)
                                ) {
                                    SnackbarController.show(
                                        "日志已分享"
                                    )
                                } else {
                                    SnackbarController.show(
                                        "导出日志失败"
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("分享日志（发送到其他应用）")
                    }

                    TextButton(
                        onClick = {
                            showLogDialog = false

                            scope.launch {
                                val ok = withContext(
                                    Dispatchers.IO
                                ) {
                                    LogExporter.saveToDownloads(
                                        context
                                    )
                                }

                                SnackbarController.show(
                                    if (ok) {
                                        "已保存到下载目录"
                                    } else {
                                        "保存失败"
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("保存到下载目录")
                    }

                    TextButton(
                        onClick = {
                            showLogDialog = false

                            scope.launch {
                                val ok = withContext(
                                    Dispatchers.IO
                                ) {
                                    LogExporter.clearLogcat()
                                }

                                SnackbarController.show(
                                    if (ok) {
                                        "日志缓存已清空"
                                    } else {
                                        "清空失败"
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("清空日志缓存（logcat -c）")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogDialog = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 关闭「下载调试」的二次确认：关闭会清空已记录的全部调试日志，且不可恢复
    if (showDisableDownloadDebugConfirm) {
        AlertDialog(
            onDismissRequest = { showDisableDownloadDebugConfirm = false },
            title = { Text("关闭下载调试？") },
            text = {
                Text(
                    "关闭后会清空已记录的全部下载调试日志，且无法恢复；" +
                        "「全量 SHA-256」也会被一并关闭（下次开启下载调试后需手动重新开启）。确定要关闭吗？"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDisableDownloadDebugConfirm = false
                    downloadDebugOn = false
                    ThemeController.setDownloadDebug(context, false)
                    // 关闭即清空：DownloadDebugLog.setEnabled(false) 内部会 clear()
                    DownloadDebugLog.setEnabled(false)
                    fullShaOn = false
                    settingsRepo.fullFileSha256 = false
                    SnackbarController.show("下载调试已关闭，日志已清空；全量 SHA-256 已一并关闭")
                }) { Text("关闭并清空") }
            },
            dismissButton = {
                TextButton(onClick = { showDisableDownloadDebugConfirm = false }) { Text("取消") }
            }
        )
    }

    // 线程数选择弹窗（按平台）
    if (showThreadsDialog) {
        AlertDialog(
            onDismissRequest = {
                showThreadsDialog = false
            },
            title = {
                Text("下载线程数")
            },
            text = {
                Column {
                    Text(
                        text = "按网盘分别设置分片并发数；线程数不是越多越好，适当调整",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 实测学习结果：该平台历史样本推出的饱和线程数（没有样本就不显示，避免空话）
                    val learnedHints = threadPlatforms.mapNotNull { item ->
                        settingsRepo.learnedThreadsFor(item.platform)?.let { item.label to it }
                    }
                    if (learnedHints.isNotEmpty()) {
                        Text(
                            text = "实测最佳：" + learnedHints.joinToString("、") { "${it.first} ${it.second} 线程" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(
                        modifier = Modifier.height(8.dp)
                    )

                    threadPlatforms.forEach { item ->
                        val current = settingsRepo
                            .downloadThreadsFor(item.platform)

                        val isXunlei =
                            item.platform == DownloadPlatform.XUNLEI

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isXunlei) {
                                    selectedThreadPlatform = item
                                    showPlatformThreadDialog = true
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )

                            Text(
                                text = if (isXunlei) {
                                    "固定 8 线程"
                                } else {
                                    "$current 线程"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isXunlei) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )

                            if (!isXunlei) {
                                Spacer(
                                    modifier = Modifier.width(4.dp)
                                )

                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showThreadsDialog = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 单个平台线程数选择
    if (showPlatformThreadDialog) {
        val current = settingsRepo.downloadThreadsFor(
            selectedThreadPlatform.platform
        )

        AlertDialog(
            onDismissRequest = {
                showPlatformThreadDialog = false
            },
            title = {
                Text("${selectedThreadPlatform.label}线程数")
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    threadOptions.chunked(2).forEach { rowValues ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowValues.forEach { value ->
                                RadioThreadRow(
                                    value = value,
                                    threads = current,
                                    onSelect = { v ->
                                        settingsRepo.setDownloadThreads(
                                            selectedThreadPlatform.platform,
                                            v
                                        )
                                        showPlatformThreadDialog = false
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (rowValues.size == 1) {
                                Spacer(
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPlatformThreadDialog = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 导出认证信息弹窗（AES 加密密码 + 导出范围）
    if (showExportAuthDialog) {
        ExportAuthDialog(
            onDismiss = {
                showExportAuthDialog = false
            },
            onConfirm = { password, onlyLoggedIn ->
                showExportAuthDialog = false
                isExporting = true

                scope.launch {
                    try {
                        val content = runCatching {
                            withContext(Dispatchers.IO) {
                                backupManager.export(
                                    password,
                                    onlyLoggedIn, context
                                )
                            }
                        }.getOrNull()

                        if (content == null) {
                            SnackbarController.show("导出失败")
                            return@launch
                        }

                        val encrypted = true

                        val saved = withContext(Dispatchers.IO) {
                            backupManager.saveToDownloads(
                                context,
                                content,
                                encrypted
                            )
                        }

                        SnackbarController.show(
                            if (saved) {
                                "已加密导出到下载目录"
                            } else {
                                "导出失败"
                            }
                        )
                    } finally {
                        isExporting = false
                    }
                }
            }
        )
    }

    // 导入加密备份
    if (showImportAuthDialog) {
        ImportAuthDialog(
            onDismiss = {
                showImportAuthDialog = false
                pendingImportContent = null
            },
            onConfirm = { password ->
                showImportAuthDialog = false

                val content = pendingImportContent
                pendingImportContent = null

                if (content != null) {
                    isImporting = true

                    scope.launch {
                        try {
                            val count = try {
                                withContext(Dispatchers.IO) {
                                    backupManager.import(
                                        content,
                                        password, context
                                    )
                                }
                            } catch (
                                e: javax.crypto.AEADBadTagException
                            ) {
                                SnackbarController.show(
                                    "密码错误，解密失败"
                                )
                                return@launch
                            } catch (e: Exception) {
                                SnackbarController.show(
                                    "导入失败：${e.message}"
                                )
                                return@launch
                            }

                            SnackbarController.show(
                                "已恢复 $count 个平台的认证信息"
                            )
                        } finally {
                            isImporting = false
                        }
                    }
                }
            }
        )
    }

    if (isExporting) {
        OperationLoadingDialog("正在导出认证…")
    }

    if (isImporting) {
        OperationLoadingDialog("正在导入认证…")
    }

    // WebDAV 配置（地址 + 账号 + 密码）
    if (showWebDavConfigDialog) {
        WebDavConfigDialog(
            initialUrl = settingsRepo.webDavUrl,
            initialUser = settingsRepo.webDavUser,
            initialPassword = settingsRepo.webDavPassword,
            onDismiss = {
                showWebDavConfigDialog = false
            },
            onConfirm = { url, user, password ->
                settingsRepo.webDavUrl = url
                settingsRepo.webDavUser = user
                settingsRepo.webDavPassword = password
                showWebDavConfigDialog = false

                SnackbarController.show("WebDAV 配置已保存")
            }
        )
    }

    // 备份到 WebDAV（口令留空 = 导出明文备份，对话框里有提醒）
    if (showWebDavBackupDialog) {
        WebDavBackupDialog(
            onDismiss = {
                showWebDavBackupDialog = false
            },
            onConfirm = { password ->
                showWebDavBackupDialog = false
                webDavBusyText = "正在上传备份到 WebDAV…"

                scope.launch {
                    try {
                        val content = withContext(Dispatchers.IO) {
                            backupManager.export(
                                password.ifBlank { null },
                                true,
                                context
                            )
                        }

                        val client = WebDavClient(
                            settingsRepo.webDavUrl,
                            settingsRepo.webDavUser,
                            settingsRepo.webDavPassword
                        )

                        withContext(Dispatchers.IO) {
                            client.upload(
                                SettingsRepository.WEBDAV_BACKUP_FILE,
                                content
                            )
                        }

                        SnackbarController.show(
                            if (password.isBlank()) {
                                "已上传明文备份到 WebDAV"
                            } else {
                                "已上传加密备份到 WebDAV"
                            }
                        )
                    } catch (e: Exception) {
                        SnackbarController.show("上传失败：${e.message}")
                    } finally {
                        webDavBusyText = null
                    }
                }
            }
        )
    }

    webDavBusyText?.let { OperationLoadingDialog(it) }

    // 最大同时下载任务数
    if (showConcurrencyDialog) {
        val options = listOf(1, 2, 3, 5, 8)

        AlertDialog(
            onDismissRequest = {
                showConcurrencyDialog = false
            },
            title = {
                Text("最大同时下载任务数")
            },
            text = {
                Column {
                    options.forEach { v ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = maxConcurrent == v,
                                onClick = {
                                    maxConcurrent = v
                                    settingsRepo.maxConcurrentDownloads = v
                                    onConcurrencyChanged()
                                    showConcurrencyDialog = false
                                }
                            )

                            Spacer(
                                modifier = Modifier.width(8.dp)
                            )

                            Text(
                                text = "同时下载 $v 个任务",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConcurrencyDialog = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 下载速度限制：预设档位和自定义 KB/s
    if (showSpeedDialog) {
        val presets = listOf(
            0L,
            1L * 1024 * 1024,
            2L * 1024 * 1024,
            5L * 1024 * 1024,
            10L * 1024 * 1024
        )

        var tempSelected by remember {
            mutableStateOf<Long?>(null)
        }

        var customKb by remember {
            mutableStateOf(
                if (
                    speedLimitBps > 0 &&
                    speedLimitBps !in presets
                ) {
                    (speedLimitBps / 1024).toString()
                } else {
                    ""
                }
            )
        }

        val effective = tempSelected ?: speedLimitBps

        val isCustom = when {
            tempSelected == -1L -> true

            tempSelected == null ->
                speedLimitBps > 0 &&
                    speedLimitBps !in presets

            else -> false
        }

        AlertDialog(
            onDismissRequest = {
                showSpeedDialog = false
            },
            title = {
                Text("下载速度限制")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    presets.forEach { v ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = !isCustom && effective == v,
                                onClick = {
                                    tempSelected = v
                                }
                            )

                            Spacer(
                                modifier = Modifier.width(8.dp)
                            )

                            Text(
                                text = if (v == 0L) {
                                    "不限速"
                                } else {
                                    speedLimitText(v)
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isCustom,
                            onClick = {
                                tempSelected = -1L

                                if (
                                    speedLimitBps > 0 &&
                                    speedLimitBps !in presets &&
                                    customKb.isBlank()
                                ) {
                                    customKb = (
                                        speedLimitBps / 1024
                                    ).toString()
                                }
                            }
                        )

                        Spacer(
                            modifier = Modifier.width(8.dp)
                        )

                        OutlinedTextField(
                            value = customKb,
                            onValueChange = {
                                customKb = it
                                    .filter(Char::isDigit)
                                    .take(6)
                                tempSelected = -1L
                            },
                            modifier = Modifier.weight(1f),
                            label = {
                                Text("自定义 KB/s")
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number
                            ),
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isCustom) {
                            val kb = customKb
                                .toLongOrNull()
                                ?.coerceAtLeast(1L)

                            if (kb != null) {
                                speedLimitBps = kb * 1024
                                settingsRepo.downloadSpeedLimit =
                                    kb * 1024
                            }
                        } else if (tempSelected != null) {
                            val v = tempSelected ?: speedLimitBps
                            speedLimitBps = v
                            settingsRepo.downloadSpeedLimit = v
                        }

                        showSpeedDialog = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSpeedDialog = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 失败自动重试次数
    if (showRetryDialog) {
        val options = listOf(0, 1, 2, 3, 5, 8, 10)

        AlertDialog(
            onDismissRequest = {
                showRetryDialog = false
            },
            title = {
                Text("失败自动重试")
            },
            text = {
                Column {
                    options.forEach { v ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = retryCount == v,
                                onClick = {
                                    retryCount = v
                                    settingsRepo.downloadRetryCount = v
                                    showRetryDialog = false
                                }
                            )

                            Spacer(
                                modifier = Modifier.width(8.dp)
                            )

                            Text(
                                text = if (v == 0) {
                                    "不自动重试"
                                } else {
                                    "失败后自动重试 $v 次"
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRetryDialog = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 锁屏保持下载：引导加入忽略电池优化白名单
    if (showBatteryDialog) {
        AlertDialog(
            onDismissRequest = {
                showBatteryDialog = false
            },
            title = {
                Text("保持后台下载")
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.settings_battery_optimization_message,
                        appName
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatteryDialog = false

                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse(
                                        "package:${context.packageName}"
                                    )
                                )
                            )
                        }
                    }
                ) {
                    Text("前往设置")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBatteryDialog = false
                    }
                ) {
                    Text("暂不")
                }
            }
        )
    }

    if (showBaiduP2pDialog) {
        BaiduP2pSettingsDialog(
            mode = baiduDownloadMode,
            workers = baiduP2pWorkers,
            slowSeconds = baiduP2pSlowSeconds,
            slowKbps = baiduP2pSlowKbps,
            minRemainKb = baiduP2pMinRemainKb,
            onDismiss = { showBaiduP2pDialog = false },
            onConfirm = { newMode, newWorkers, newSeconds, newKbps, newMinRemain ->
                baiduDownloadMode = newMode
                baiduP2pWorkers = newWorkers
                baiduP2pSlowSeconds = newSeconds
                baiduP2pSlowKbps = newKbps
                baiduP2pMinRemainKb = newMinRemain
                settingsRepo.baiduDownloadMode = newMode
                settingsRepo.baiduP2pWorkers = newWorkers
                settingsRepo.baiduP2pSlowSeconds = newSeconds
                settingsRepo.baiduP2pSlowKbps = newKbps
                settingsRepo.baiduP2pMinRemainKb = newMinRemain
                showBaiduP2pDialog = false
            }
        )
    }
}

/**
 * 百度网盘设置：下载方式 + P2P 线程/低速切换参数。
 *
 * 保存时按后端可接受范围修正：线程 1..32、窗口 1..120 秒、
 * 速度 1..1048576 KiB/s、最小分片 0..4194304 KiB。
 */
@Composable
private fun BaiduP2pSettingsDialog(
    mode: String,
    workers: Int,
    slowSeconds: Int,
    slowKbps: Int,
    minRemainKb: Int,
    onDismiss: () -> Unit,
    onConfirm: (String, Int, Int, Int, Int) -> Unit
) {
    var editMode by remember { mutableStateOf(mode) }
    var workersText by remember { mutableStateOf(workers.toString()) }
    var secondsText by remember { mutableStateOf(slowSeconds.toString()) }
    var kbpsText by remember { mutableStateOf(slowKbps.toString()) }
    var minRemainText by remember { mutableStateOf(minRemainKb.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("百度网盘") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("下载方式", style = MaterialTheme.typography.titleSmall)
                BaiduModeRow(
                    title = "CDN / HTTP 直链",
                    description = "使用 locatedownload 返回的明文节点，兼容性最好。",
                    selected = editMode == SettingsRepository.BAIDU_DOWNLOAD_MODE_CDN,
                    onSelect = { editMode = SettingsRepository.BAIDU_DOWNLOAD_MODE_CDN }
                )
                BaiduModeRow(
                    title = "P2P（只下载、不上传）",
                    description = "按 Seed range_list 调度 TPDATA；不监听端口、不做种、不接受上传。",
                    selected = editMode == SettingsRepository.BAIDU_DOWNLOAD_MODE_P2P,
                    onSelect = { editMode = SettingsRepository.BAIDU_DOWNLOAD_MODE_P2P }
                )
                if (editMode == SettingsRepository.BAIDU_DOWNLOAD_MODE_P2P) {
                    Text(
                        "P2P 参数（可直接输入任意数值，保存时自动修正到有效范围）",
                        style = MaterialTheme.typography.titleSmall
                    )
                    OutlinedTextField(
                        value = workersText,
                        onValueChange = { input -> workersText = input.filter { it in '0'..'9' } },
                        label = { Text("下载线程数（1-32）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secondsText,
                        onValueChange = { input -> secondsText = input.filter { it in '0'..'9' } },
                        label = { Text("低速判定窗口（秒，1-120）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = kbpsText,
                        onValueChange = { input -> kbpsText = input.filter { it in '0'..'9' } },
                        label = { Text("低速阈值（KiB/s，1-1048576）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = minRemainText,
                        onValueChange = { input -> minRemainText = input.filter { it in '0'..'9' } },
                        label = { Text("最小切换分片（KiB，0-4194304）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "窗口内平均速度低于阈值，且当前分片不小于最小切换分片时，断开当前节点换下一个；全部候选失败后自动走 CDN。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(
                    editMode,
                    workersText.toIntOrNull()?.coerceIn(1, 32) ?: workers,
                    secondsText.toIntOrNull()?.coerceIn(1, 120) ?: slowSeconds,
                    kbpsText.toIntOrNull()?.coerceIn(1, 1_048_576) ?: slowKbps,
                    minRemainText.toIntOrNull()?.coerceIn(0, 4_194_304) ?: minRemainKb
                )
            }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun BaiduModeRow(
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 导出认证弹窗：AES 加密密码 + 导出范围（仅已登录 / 全部绑定） */
@Composable
private fun ExportAuthDialog(
    onDismiss: () -> Unit,
    onConfirm: (password: String, onlyLoggedIn: Boolean) -> Unit
) {
    var password by remember {
        mutableStateOf("")
    }
    var onlyLoggedIn by remember {
        mutableStateOf(true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出认证信息") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "设置至少 8 位密码对认证文件进行 AES 加密。密码请务必牢记，丢失无法找回。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text("加密密码（至少 8 位）")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    singleLine = true
                )

                Text(
                    text = "导出范围",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = onlyLoggedIn,
                        onClick = {
                            onlyLoggedIn = true
                        }
                    )

                    Spacer(
                        modifier = Modifier.width(8.dp)
                    )

                    Text(
                        text = "仅导出当前已登录的网盘",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("仅导出当前已登录的账号", style = MaterialTheme.typography.bodyMedium)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = !onlyLoggedIn,
                        onClick = {
                            onlyLoggedIn = false
                        }
                    )

                    Spacer(
                        modifier = Modifier.width(8.dp)
                    )

                    Text(
                        text = "导出全部绑定的网盘",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("导出全部绑定的账号", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(password, onlyLoggedIn)
                },
                enabled = password.length >= 8
            ) {
                Text("导出")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

/** 导入加密备份弹窗 */
@Composable
private fun ImportAuthDialog(
    onDismiss: () -> Unit,
    onConfirm: (password: String) -> Unit
) {
    var password by remember {
        mutableStateOf("")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入认证信息") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "该备份文件已加密，请输入导出时设置的密码进行解密。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text("解密密码")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(password)
                },
                enabled = password.isNotBlank()
            ) {
                Text("解密并导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

/**
 * WebDAV 配置弹窗：地址 + 账号 + 密码，带一次「测试连接」。
 *
 * 测试与保存分开是有意的：地址写错、密码记错都能在保存前当场发现，
 * 而不是等到备份时再看一句「上传失败：HTTP 401」。
 */
@Composable
private fun WebDavConfigDialog(
    initialUrl: String,
    initialUser: String,
    initialPassword: String,
    onDismiss: () -> Unit,
    onConfirm: (url: String, user: String, password: String) -> Unit
) {
    var url by remember {
        mutableStateOf(initialUrl)
    }
    var user by remember {
        mutableStateOf(initialUser)
    }
    var password by remember {
        mutableStateOf(initialPassword)
    }
    var testing by remember {
        mutableStateOf(false)
    }
    var testMessage by remember {
        mutableStateOf<String?>(null)
    }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("WebDAV 配置") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "把认证备份同步到自己的 WebDAV 目录（坚果云、Nextcloud、群晖等都可以）。地址填到目录为止，不要带文件名。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        testMessage = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("地址") },
                    placeholder = { Text("https://dav.example.com/dav/backup") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri
                    ),
                    singleLine = true
                )

                OutlinedTextField(
                    value = user,
                    onValueChange = {
                        user = it
                        testMessage = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("用户名") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        testMessage = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    singleLine = true
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            testing = true
                            testMessage = null

                            scope.launch {
                                val result = runCatching {
                                    WebDavClient(
                                        url.trim(),
                                        user.trim(),
                                        password
                                    ).testConnection().getOrThrow()
                                }

                                testMessage = result.fold(
                                    onSuccess = { "连接成功" },
                                    onFailure = { "连接失败：${it.message}" }
                                )
                                testing = false
                            }
                        },
                        enabled = !testing && url.isNotBlank()
                    ) {
                        Text(if (testing) "正在测试…" else "测试连接")
                    }

                    if (testing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .width(18.dp)
                                .height(18.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }

                testMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (message.startsWith("连接成功")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(url.trim(), user.trim(), password) },
                enabled = url.isNotBlank() && user.isNotBlank()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

/** 备份到 WebDAV：口令可选，留空就是明文上传（对话框里说清后果） */
@Composable
private fun WebDavBackupDialog(
    onDismiss: () -> Unit,
    onConfirm: (password: String) -> Unit
) {
    var password by remember {
        mutableStateOf("")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("备份到 WebDAV") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "备份文件名为 ${SettingsRepository.WEBDAV_BACKUP_FILE}，上传成功会覆盖上一次的备份。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "强烈建议设置口令：留空则上传明文备份，任何能访问该目录的人都能读到你的 Cookie / JWT。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("加密密码（推荐至少 8 位）") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(password) }) {
                Text(if (password.isBlank()) "上传明文备份" else "上传加密备份")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

/** 导入或导出处理中的加载弹窗 */
@Composable
private fun OperationLoadingDialog(message: String) {
    AlertDialog(
        onDismissRequest = {},
        title = {
            Text(message)
        },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        },
        confirmButton = {},
        dismissButton = {}
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = 4.dp,
            bottom = 8.dp
        )
    )
}

/** 设置项：仅保留普通点击 */
@Composable
private fun SettingsItem(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null
) {
    val shape = MaterialTheme.shapes.large
    val interactionSource = remember {
        MutableInteractionSource()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(
                modifier = Modifier.width(12.dp)
            )

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )

                Spacer(
                    modifier = Modifier.height(2.dp)
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

/** 线程数单选行 */
@Composable
private fun RadioThreadRow(
    value: Int,
    threads: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = threads == value,
            onClick = {
                onSelect(value)
            }
        )

        Spacer(
            modifier = Modifier.width(8.dp)
        )

        Text(
            text = "$value 线程",
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

/** 速度限制展示文案 */
private fun speedLimitText(bps: Long): String {
    if (bps <= 0) return "不限速"

    return if (bps >= 1024 * 1024) {
        val mb = bps / (1024.0 * 1024.0)

        if (mb >= 10) {
            String.format("%.0f MB/s", mb)
        } else {
            String.format("%.1f MB/s", mb)
        }
    } else {
        "${bps / 1024} KB/s"
    }
}
