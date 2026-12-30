package com.yunx.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.Color
import com.yunx.app.ui.components.ClipboardLinkDetector
import com.yunx.app.ui.components.ClipboardSmartCapsule
import com.yunx.app.ui.components.DetectedClipboardLink
import com.yunx.app.ui.components.FloatingDownloadCapsule
import com.yunx.app.ui.screens.PanSearchSheet
import com.yunx.app.ui.theme.LiquidGlassVariant
import com.yunx.app.ui.theme.ProvideAccessibilityVisual
import com.yunx.app.ui.theme.ScrollEdgeFade
import com.yunx.app.ui.theme.VisualAccessibilityState
import com.yunx.app.ui.theme.liquidGlassSurface
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import android.content.res.Configuration
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.yunx.app.data.announcement.AnnouncementReadStore
import com.yunx.app.data.network.GitHubApi
import com.yunx.app.data.network.GitHubLinkParser
import com.yunx.app.data.network.GitHubTokenStore
import com.yunx.app.data.network.GuangYaApi
import com.yunx.app.data.network.ILanzouApi
import com.yunx.app.data.network.LanzouApi
import com.yunx.app.data.network.Pan115Api
import com.yunx.app.data.network.TokenCheck
import com.yunx.app.data.security.CredentialStore
import com.yunx.app.data.repository.GuangYaAccountRepository
import com.yunx.app.data.repository.GuangYaResolveRepository
import com.yunx.app.data.repository.ILanzouAccountRepository
import com.yunx.app.data.repository.ILanzouResolveRepository
import com.yunx.app.data.repository.LanzouAccountRepository
import com.yunx.app.data.repository.LanzouResolveRepository
import com.yunx.app.data.repository.Pan115AccountRepository
import com.yunx.app.data.repository.Pan115ResolveRepository
import com.yunx.app.ui.login.GuangYaLoginScreen
import com.yunx.app.ui.login.ILanzouLoginScreen
import com.yunx.app.ui.login.LanzouLoginScreen
import com.yunx.app.ui.login.Pan115LoginScreen
import com.yunx.app.ui.login.XunleiWebLoginScreen
import com.yunx.app.ui.screens.AnnouncementPopupDialog
import com.yunx.app.ui.screens.AnnouncementScreen
import com.yunx.app.ui.screens.AnnouncementUnreadBadge
import com.yunx.app.ui.screens.DownloadEngineScreen
import com.yunx.app.ui.screens.HistoryScreen
import com.yunx.app.ui.viewmodel.AnnouncementViewModel
import com.yunx.app.ui.viewmodel.HistoryViewModel
import com.yunx.app.data.repository.AccountDirectory
import com.yunx.app.ui.viewmodel.MultiAccountViewModel
import com.yunx.app.data.download.DownloadPlatform
import com.yunx.app.ui.theme.ThemeController
import com.yunx.app.ui.viewmodel.GuangYaAccountViewModel
import com.yunx.app.ui.viewmodel.GuangYaCloudViewModel
import com.yunx.app.ui.viewmodel.ILanzouAccountViewModel
import com.yunx.app.ui.viewmodel.ILanzouCloudViewModel
import com.yunx.app.ui.viewmodel.LanzouAccountViewModel
import com.yunx.app.ui.viewmodel.LanzouCloudViewModel
import com.yunx.app.ui.viewmodel.Pan115AccountViewModel
import com.yunx.app.ui.viewmodel.Pan115CloudViewModel
import com.yunx.app.data.network.GitHubLinkType
import com.yunx.app.data.db.AppDatabase
import com.yunx.app.data.db.DownloadTaskEntity
import com.yunx.app.data.db.HistoryEntity
import com.yunx.app.data.download.DownloadManager
import com.yunx.app.data.download.DownloadManagerHolder
import com.yunx.app.data.backup.AuthBackupManager
import com.yunx.app.data.network.BaiduApi
import com.yunx.app.data.network.C139Api
import com.yunx.app.data.network.C139DeviceInfo
import com.yunx.app.data.network.Pan123Api
import com.yunx.app.data.network.QuarkApi
import com.yunx.app.data.network.UCApi
import com.yunx.app.data.network.XunleiApi
import com.yunx.app.data.prefs.SettingsRepository
import com.yunx.app.data.update.UpdateChecker
import com.yunx.app.data.repository.BaiduAccountRepository
import com.yunx.app.data.repository.BaiduResolveRepository
import com.yunx.app.data.repository.C139AccountRepository
import com.yunx.app.data.repository.C139ResolveRepository
import com.yunx.app.data.repository.Pan123AccountRepository
import com.yunx.app.data.repository.Pan123ResolveRepository
import com.yunx.app.data.repository.QuarkAccountRepository
import com.yunx.app.data.repository.QuarkResolveRepository
import com.yunx.app.data.repository.UCAccountRepository
import com.yunx.app.data.repository.UCResolveRepository
import com.yunx.app.data.repository.XunleiAccountRepository
import com.yunx.app.data.repository.XunleiResolveRepository
import com.yunx.app.ui.login.BaiduLoginScreen
import com.yunx.app.ui.login.C139LoginScreen
import com.yunx.app.ui.login.Pan123LoginScreen
import com.yunx.app.ui.login.QuarkLoginScreen
import com.yunx.app.ui.login.UCLoginScreen
import com.yunx.app.ui.login.XunleiLoginScreen
import com.yunx.app.ui.login.XunleiVerifyWebViewScreen
import com.yunx.app.ui.navigation.MainTab
import com.yunx.app.ui.screens.AboutScreen
import com.yunx.app.ui.screens.BookmarkScreen
import com.yunx.app.ui.screens.DownloadScreen
import com.yunx.app.ui.screens.DownloadHistoryScreen
import com.yunx.app.ui.screens.LinkOpenScreen
import com.yunx.app.ui.screens.MultiAccountDownloadScreen
import com.yunx.app.ui.login.VideoLoginScreen
import com.yunx.app.ui.preview.MediaPreviewScreen
import com.yunx.app.ui.preview.PreviewLauncher
import com.yunx.app.data.network.video.VideoPlatform
import com.yunx.app.data.repository.VideoAccountRepository
import com.yunx.app.data.repository.VideoParseRepository
import com.yunx.app.ui.screens.DriveScreen
import com.yunx.app.ui.screens.OnboardingScreen
import com.yunx.app.ui.screens.ResolveScreen
import com.yunx.app.ui.screens.SettingsScreen
import com.yunx.app.ui.screens.ThemeScreen
import com.yunx.app.ui.screens.UpdateDialog
import com.yunx.app.ui.viewmodel.BaiduAccountViewModel
import com.yunx.app.ui.viewmodel.BaiduCloudViewModel
import com.yunx.app.ui.viewmodel.BookmarkViewModel
import com.yunx.app.ui.viewmodel.C139AccountViewModel
import com.yunx.app.ui.viewmodel.C139CloudViewModel
import com.yunx.app.ui.viewmodel.DownloadViewModel
import com.yunx.app.ui.viewmodel.DriveQuotaViewModel
import com.yunx.app.ui.viewmodel.Pan123AccountViewModel
import com.yunx.app.ui.viewmodel.Pan123CloudViewModel
import com.yunx.app.ui.viewmodel.QuarkAccountViewModel
import com.yunx.app.ui.viewmodel.QuarkCloudViewModel
import com.yunx.app.ui.viewmodel.ResolveViewModel
import com.yunx.app.ui.viewmodel.VideoAccountViewModel
import com.yunx.app.util.AppLinks
import com.yunx.app.ui.viewmodel.UCCoudViewModel
import com.yunx.app.ui.viewmodel.UCAccountViewModel
import com.yunx.app.ui.viewmodel.XunleiAccountViewModel
import com.yunx.app.ui.viewmodel.XunleiCloudViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map

/**
 * 主页框架：
 * - 主页面统一使用紧凑 TopAppBar，标题高度与二级页面保持一致；
 * - 导航 Tab（解析 / 网盘 / 下载 / 设置）：竖屏为底部导航栏（NavigationBar），横屏切换为侧边导航栏（NavigationRail）；
 * - 通过 SaveableStateHolder 保存各页面状态，切换 Tab 再切回来不会重置；
 * - 夸克登录页全屏覆盖展示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    /** 外部来源请求直接打开的 Tab（如点击实况通知 → 下载页）；null = 用默认「解析」页 */
    openTab: MainTab? = null,

    /** [openTab] 被消费后回调：调用方负责清空它，避免旋转/重组时重复切页 */
    onOpenTabConsumed: () -> Unit = {},

    /** 深链接 / 外部分享拿到的待解析文本（分享链接、中文口令、带链接的文案都行）；null = 没有 */
    incomingLink: String? = null,

    /** [incomingLink] 被解析页接手后回调（调用方清空，避免重组时重复解析） */
    onIncomingLinkConsumed: () -> Unit = {},

    /** 深链接拿到的直链 / 磁力：走下载页「添加下载任务」弹窗预填 */
    incomingAddUrl: String? = null,

    /** [incomingAddUrl] 被下载页接手后回调 */
    onIncomingAddUrlConsumed: () -> Unit = {}
) {
    var currentTab by rememberSaveable { mutableStateOf(MainTab.Resolve) }

    // 账号页顶栏「排序」：弹窗和网盘列表都在 DriveScreen，但入口按钮画在全局顶栏，
    // 所以开关状态提升到本层（弹窗内容由 DriveScreen 渲染）。
    var showDriveSort by rememberSaveable { mutableStateOf(false) }
    // 账号页是否正停在某个网盘的浏览子页：子页打开时隐藏「排序」按钮（它只属于账号列表）
    var driveSubPageOpen by rememberSaveable { mutableStateOf(false) }

    // 实况通知等外部来源请求切 Tab：读一次即消费（清空由调用方做）
    LaunchedEffect(openTab) {
        if (openTab != null) {
            currentTab = openTab
            onOpenTabConsumed()
        }
    }
    var showQuarkLogin by rememberSaveable { mutableStateOf(false) }
    var showUCLogin by rememberSaveable { mutableStateOf(false) }
    var showXunleiLogin by rememberSaveable { mutableStateOf(false) }
    var showXunleiVerify by rememberSaveable { mutableStateOf(false) }
    var xunleiVerifyUrl by rememberSaveable { mutableStateOf("") }
    var xunleiVerifyDeviceId by rememberSaveable { mutableStateOf("") }
    var showBaiduLogin by rememberSaveable { mutableStateOf(false) }
    var showC139Login by rememberSaveable { mutableStateOf(false) }
    var showPan123Login by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showTheme by rememberSaveable { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    // 从解析历史重新打开时，把保存的链接 / 提取码交给解析页自动发起解析
    var pendingHistoryLink by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingHistoryPwd by rememberSaveable { mutableStateOf<String?>(null) }
    var showDownloadHistory by rememberSaveable { mutableStateOf(false) }
    var showGopeed by rememberSaveable { mutableStateOf(false) }
    var showAnnouncements by rememberSaveable { mutableStateOf(false) }
    var announcementDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    var showXunleiWebLogin by rememberSaveable { mutableStateOf(false) }
    var showGitHubTokenDialog by rememberSaveable { mutableStateOf(false) }
    var showPan115Login by rememberSaveable { mutableStateOf(false) }
    var showGuangYaLogin by rememberSaveable { mutableStateOf(false) }
    var showILanzouLogin by rememberSaveable { mutableStateOf(false) }
    var showLanzouLogin by rememberSaveable { mutableStateOf(false) }
    // 视频平台登录页：null = 不展示；否则为正在登录的平台
    var videoLoginPlatform by rememberSaveable { mutableStateOf<VideoPlatform?>(null) }
    // 本次视频登录是否算「新增账号」（账号弹窗点「添加账号」时为 true，登录后落成新的一行）
    var videoLoginAsNewAccount by rememberSaveable { mutableStateOf(false) }
    // 叠加页：链接唤起 / 多账号下载
    var showLinkOpen by rememberSaveable { mutableStateOf(false) }
    var showMultiAccountDownload by rememberSaveable { mutableStateOf(false) }
    val saveableStateHolder = rememberSaveableStateHolder()

    val context = LocalContext.current
    var githubHasTokenState by remember { mutableStateOf(GitHubTokenStore.hasToken(context)) }
    val scope = rememberCoroutineScope()
    // 横屏时使用侧边导航栏（NavigationRail），竖屏保持底部导航栏（NavigationBar）
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // 首次启动引导页（context 声明后检测）
    var showOnboarding by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("yunx_prefs", android.content.Context.MODE_PRIVATE)
        showOnboarding = !prefs.getBoolean("onboarding_shown", false)
    }

    // 设置实例提到更新检测之前：下面的冷启动检查要读「自动检查更新」开关（其余入口共用同一份）
    val settings = remember { SettingsRepository(context) }

    // 后台更新检测：COS 优先，GitHub 备用；失败静默，手动检查显示失败原因。
    var showUpdateDialog by remember { mutableStateOf(false) }
    var pendingRelease by remember { mutableStateOf<UpdateChecker.Release?>(null) }
    LaunchedEffect(Unit) {
        // 关掉「自动检查更新」后不再在冷启动请求更新信息；
        // 设置页的「检查更新」按钮走的是另一条路，不受影响
        if (!settings.autoCheckUpdate) return@LaunchedEffect
        val release = (UpdateChecker.fetchLatestRelease(includePrerelease = com.yunx.app.ui.theme.ThemeController.acceptPrereleaseUpdate) as? UpdateChecker.CheckResult.Success)?.release ?: return@LaunchedEffect
        val prefs = context.getSharedPreferences("yunx_prefs", android.content.Context.MODE_PRIVATE)
        val ignored = prefs.getString("ignored_version", "")
        if (UpdateChecker.isNewer(release, context) &&
            release.tagName != ignored &&
            "${release.tagName}:${release.versionCode ?: 0}" != prefs.getString("notified_update", "")
        ) {
            pendingRelease = release
            showUpdateDialog = true
        }
    }
    val announcementReadStore = remember { AnnouncementReadStore(context) }
    val announcementViewModel: AnnouncementViewModel = viewModel(factory = AnnouncementViewModel.Factory(announcementReadStore))
    val unreadAnnouncementCount by announcementViewModel.unreadCount.collectAsState()
    val popupAnnouncement by announcementViewModel.popup.collectAsState()
    LaunchedEffect(Unit) { announcementViewModel.checkStartup() }
    var credentialLostNotice by remember { mutableStateOf(CredentialStore.hasKeyLostNotice(context)) }
    val api = remember { QuarkApi() }
    val ucApi = remember { UCApi() }
    val xunleiApi = remember { XunleiApi() }
    val baiduApi = remember {
        BaiduApi(downloadModeProvider = { settings.baiduDownloadMode })
    }
    val appContext = context.applicationContext
    val c139Api = remember(appContext) {
        C139Api(deviceInfoProvider = { C139DeviceInfo.from(appContext) })
    }
    val pan123Api = remember { Pan123Api() }
    val pan115Api = remember { Pan115Api() }
    val guangyaApi = remember { GuangYaApi() }
    val ilanzouApi = remember { ILanzouApi() }
    val lanzouApi = remember { LanzouApi() }
    val db = remember { AppDatabase.get(context) }
    val repository = remember {
        QuarkAccountRepository(db.quarkAccountDao(), api)
    }
    val ucRepository = remember {
        UCAccountRepository(db.ucAccountDao(), ucApi)
    }
    val xunleiRepository = remember {
        XunleiAccountRepository(db.xunleiAccountDao(), xunleiApi)
    }
    val baiduRepository = remember {
        BaiduAccountRepository(db.baiduAccountDao(), baiduApi)
    }
    val c139Repository = remember {
        C139AccountRepository(db.c139AccountDao())
    }
    val pan123Repository = remember {
        Pan123AccountRepository(db.pan123AccountDao(), pan123Api)
    }
    val pan115Repository = remember {
        Pan115AccountRepository(db.pan115AccountDao(), pan115Api)
    }
    val guangyaRepository = remember {
        GuangYaAccountRepository(db.guangyaAccountDao(), guangyaApi)
    }
    // 光鸭业务 API（个人盘 / 分享）必须带 did 设备头：从仓库缓存的 deviceId 同步注入
    guangyaApi.deviceIdProvider = { guangyaRepository.cachedDeviceId() }
    val ilanzouRepository = remember {
        ILanzouAccountRepository(db.ilanzouAccountDao(), ilanzouApi)
    }
    val lanzouRepository = remember {
        LanzouAccountRepository(db.lanzouAccountDao(), lanzouApi)
    }
    // 认证备份：打包/恢复各平台凭证（网盘 + 视频解析平台）
    val backupManager = remember {
        AuthBackupManager(
            db.quarkAccountDao(),
            db.ucAccountDao(),
            db.xunleiAccountDao(),
            db.baiduAccountDao(),
            db.c139AccountDao(),
            db.pan123AccountDao(),
            db.pan115AccountDao(),
            db.guangyaAccountDao(),
            db.ilanzouAccountDao(),
            db.lanzouAccountDao(),
            db.videoAccountDao()
        )
    }
    // 下载管理器：全局单例（DownloadManagerHolder）—— 主界面、控制中心快捷磁贴、
    // 悬浮解析窗都从这里取同一个实例，共享调度池 / 并发限制 / 前台服务引用计数；
    // 各自 new 一个会出现两处同时写同一个 taskId 的进度、并发上限翻倍、通知被提前撤掉。
    // 下载客户端仍由全局 HttpClients 统一管理（大 Dispatcher 保障分片并发，不锁死 CDN host；
    // 并支持隐藏菜单「忽略 SSL 证书」开关，抓包调试时即时生效，无需重启）
    val downloadManager = remember { DownloadManagerHolder.get(context) }
    var showPanSearch by rememberSaveable { mutableStateOf(false) }
    var detectedClipLink by remember { mutableStateOf<DetectedClipboardLink?>(null) }
    var dismissedClipText by remember { mutableStateOf("") }
    val allDownloadTasks by downloadManager.tasks.collectAsState(initial = emptyList())
    val allDownloadStats by downloadManager.stats.collectAsState()
    LaunchedEffect(Unit) {
        VisualAccessibilityState.reduceTransparency = settings.reduceTransparency
        VisualAccessibilityState.reduceMotion = settings.reduceMotion
    }
    LaunchedEffect(currentTab) {
        if (settings.clipboardSmartCapsule) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = runCatching { cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
            if (!clipText.isNullOrBlank() && clipText != dismissedClipText) {
                detectedClipLink = ClipboardLinkDetector.detect(clipText, settings.customParserRulesJson)
            }
        } else {
            detectedClipLink = null
        }
    }
    // 临时直链刷新：仅对个人网盘 cloud 来源生效；分享链接来源需要额外会话上下文，暂不自动刷新。
    downloadManager.sourceRefresher = refresher@{ task ->
        if (task.sourceType != com.yunx.app.data.download.DownloadSourceType.CLOUD) {
            return@refresher null
        }

        when (task.platform) {
            com.yunx.app.data.download.DownloadPlatform.QUARK -> {
                val cookie = repository.getFreshCookie() ?: return@refresher null
                val link = api.getDownloadLink(task.sourceFileId, cookie) ?: return@refresher null
                com.yunx.app.data.download.CloudDownloadSource(
                    url = com.yunx.app.data.network.QuarkCdn.fastest(link.downloadUrl, cookie),
                    fileName = task.fileName,
                    fileSize = link.size,
                    headers = mapOf(
                        "Cookie" to cookie,
                        "User-Agent" to com.yunx.app.data.network.QuarkConstants.API_USER_AGENT,
                        "Referer" to com.yunx.app.data.network.QuarkConstants.DOWNLOAD_REFERER
                    ),
                    platform = task.platform,
                    sourceFileId = task.sourceFileId,
                    sourceType = task.sourceType,
                    sourceContext = task.sourceContext
                )
            }

            com.yunx.app.data.download.DownloadPlatform.UC -> {
                val cookie = ucRepository.getFreshCookie() ?: return@refresher null
                val link = ucApi.cloudGetDownloadLink(task.sourceFileId, cookie) ?: return@refresher null
                com.yunx.app.data.download.CloudDownloadSource(
                    url = link.downloadUrl,
                    fileName = task.fileName,
                    fileSize = link.size,
                    headers = mapOf(
                        "Cookie" to cookie,
                        "User-Agent" to com.yunx.app.data.network.UCConstants.USER_AGENT,
                        "Referer" to com.yunx.app.data.network.UCConstants.DOWNLOAD_REFERER,
                        "Origin" to com.yunx.app.data.network.UCConstants.WEB_ORIGIN
                    ),
                    platform = task.platform,
                    sourceFileId = task.sourceFileId,
                    sourceType = task.sourceType,
                    sourceContext = task.sourceContext
                )
            }

            com.yunx.app.data.download.DownloadPlatform.XUNLEI -> {
                val account = xunleiRepository.getAccount() ?: return@refresher null
                val link = xunleiApi.getFileDetail(
                    task.sourceFileId,
                    account.accessToken,
                    account.deviceId,
                    account.captchaToken
                ) ?: return@refresher null
                com.yunx.app.data.download.CloudDownloadSource(
                    url = link.downloadUrl,
                    fileName = task.fileName,
                    fileSize = link.size,
                    headers = mapOf(
                        "User-Agent" to com.yunx.app.data.network.XunleiConstants.APP_UA
                    ),
                    platform = task.platform,
                    sourceFileId = task.sourceFileId,
                    sourceType = task.sourceType,
                    sourceContext = task.sourceContext
                )
            }

            com.yunx.app.data.download.DownloadPlatform.BAIDU -> {
                val account = baiduRepository.getAccount() ?: return@refresher null
                val url = baiduApi.locateDownload(
                    path = task.sourceFileId,
                    fsId = task.sourceFileId,
                    cookie = account.cookie,
                    fileSize = task.totalSize,
                    // 云盘任务只持久化了 fidToken（完整路径），没有单独保存 fs_id；
                    // 把路径当 fs_id 去查 P2P 的 fgid 必然失败，这里明确走 CDN 刷新。
                    forceCdn = true
                )
                com.yunx.app.data.download.CloudDownloadSource(
                    url = url,
                    fileName = task.fileName,
                    fileSize = task.totalSize,
                    headers = mapOf(
                        "Cookie" to account.cookie,
                        "User-Agent" to com.yunx.app.data.network.BaiduConstants.UA_NETDISK
                    ),
                    platform = task.platform,
                    sourceFileId = task.sourceFileId,
                    sourceType = task.sourceType,
                    sourceContext = task.sourceContext
                )
            }

            com.yunx.app.data.download.DownloadPlatform.C139 -> {
                val account = c139Repository.getAccount() ?: return@refresher null
                val link = c139Api.getDownloadUrl(task.sourceFileId, account.cookie) ?: return@refresher null
                com.yunx.app.data.download.CloudDownloadSource(
                    url = link.downloadUrl,
                    fileName = task.fileName,
                    fileSize = link.size,
                    headers = mapOf(
                        "User-Agent" to com.yunx.app.data.network.C139Constants.PC_UA,
                        "Referer" to "https://yun.139.com/"
                    ),
                    platform = task.platform,
                    sourceFileId = task.sourceFileId,
                    sourceType = task.sourceType,
                    sourceContext = task.sourceContext
                )
            }

            com.yunx.app.data.download.DownloadPlatform.PAN123 -> {
                if (task.sourceContext.isBlank()) return@refresher null
                val account = pan123Repository.getAccount() ?: return@refresher null
                val file = com.yunx.app.data.network.model.ShareFile(
                    fid = task.sourceFileId,
                    fname = task.fileName.substringAfterLast('/'),
                    fsize = task.totalSize,
                    isdir = false,
                    pdirFid = "",
                    fidToken = task.sourceContext
                )
                val link = pan123Api.getDownloadLink(file, account.accessToken) ?: return@refresher null
                com.yunx.app.data.download.CloudDownloadSource(
                    url = link.downloadUrl,
                    fileName = task.fileName,
                    fileSize = link.size,
                    headers = mapOf(
                        "User-Agent" to com.yunx.app.data.network.Pan123Constants.WEB_UA,
                        "Referer" to com.yunx.app.data.network.Pan123Constants.DOWNLOAD_REFERER
                    ),
                    platform = task.platform,
                    sourceFileId = task.sourceFileId,
                    sourceType = task.sourceType,
                    sourceContext = task.sourceContext
                )
            }

            else -> null
        }
    }

    // App 被系统结束/重启后：恢复上次处于等待或下载中的任务。
    // sourceRefresher 已在上方配置完成，因此恢复时遇到过期直链仍可安全重新取链。
    LaunchedEffect(downloadManager) {
        downloadManager.recoverInterruptedTasks()
    }

    // Android 9- 写公共 Download 需要 WRITE_EXTERNAL_STORAGE 运行时授权：
    // 下载完成保存前由 DownloadManager.storagePermissionProvider 触发动态申请，授权后自动继续保存
    var pendingStoragePermission by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        pendingStoragePermission?.complete(granted)
        pendingStoragePermission = null
    }
    downloadManager.storagePermissionProvider = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            true // Android 10+ MediaStore 无需存储权限
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            true
        } else {
            val deferred = CompletableDeferred<Boolean>()
            pendingStoragePermission = deferred
            withContext(Dispatchers.Main) {
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            deferred.await()
        }
    }
    val viewModel: QuarkAccountViewModel = viewModel(
        factory = QuarkAccountViewModel.Factory(repository)
    )
    val ucViewModel: UCAccountViewModel = viewModel(
        factory = UCAccountViewModel.Factory(ucRepository)
    )
    val xunleiViewModel: XunleiAccountViewModel = viewModel(
        factory = XunleiAccountViewModel.Factory(xunleiRepository)
    )
    val baiduViewModel: BaiduAccountViewModel = viewModel(
        factory = BaiduAccountViewModel.Factory(baiduRepository)
    )
    val c139ViewModel: C139AccountViewModel = viewModel(
        factory = C139AccountViewModel.Factory(c139Repository)
    )
    val pan123ViewModel: Pan123AccountViewModel = viewModel(
        factory = Pan123AccountViewModel.Factory(pan123Repository)
    )
    val pan115ViewModel: Pan115AccountViewModel = viewModel(
        factory = Pan115AccountViewModel.Factory(pan115Repository)
    )
    val guangyaViewModel: GuangYaAccountViewModel = viewModel(
        factory = GuangYaAccountViewModel.Factory(guangyaRepository)
    )
    val ilanzouViewModel: ILanzouAccountViewModel = viewModel(
        factory = ILanzouAccountViewModel.Factory(ilanzouRepository)
    )
    val lanzouViewModel: LanzouAccountViewModel = viewModel(
        factory = LanzouAccountViewModel.Factory(lanzouRepository)
    )
    // 多账号：账号列表 / 设主账号 / 改备注 / 退出 的统一入口
    val multiAccountViewModel: MultiAccountViewModel = viewModel(
        factory = MultiAccountViewModel.Factory(AccountDirectory(db))
    )
    val pan115LoginState = remember { pan115Repository.observeAccount().map { it != null } }
    val guangyaLoginState = remember { guangyaRepository.observeAccount().map { it != null } }
    val ilanzouLoginState = remember { ilanzouRepository.observeAccount().map { it != null } }
    val lanzouLoginState = remember { lanzouRepository.observeAccount().map { it != null } }
    val c139LoginState = remember { c139Repository.observeAccount().map { it != null } }
    val pan123LoginState = remember { pan123Repository.observeAccount().map { it != null } }
    // 夸克云盘浏览：作为网盘 Tab 内容展示（非全屏），cookie 从数据库读取（避免 StateFlow 初始值为空的竞态）；
    // 下载前经 getFreshCookie 惰性刷新 __puus（修复 AlistGo/alist#830 下载 412）
    val quarkCloudViewModel: QuarkCloudViewModel = viewModel(
        factory = QuarkCloudViewModel.Factory(
            api,
            { repository.getFreshCookie() },
            downloadManager
        )
    )
    // UC 网盘云盘浏览：点击已登录的 UC 卡片打开（cookie 从数据库读取）；
    // 取链前经 getFreshCookie 惰性刷新 __puus（与夸克同源，修复取链/直链过期失败）
    val ucCloudViewModel: UCCoudViewModel = viewModel(
        factory = UCCoudViewModel.Factory(
            ucApi,
            { ucRepository.getFreshCookie() },
            downloadManager
        )
    )
    // 迅雷 access_token 过期（401 unauthenticated）自动刷新：refresh_token 换新并持久化（对齐官方 /v1/auth/token 抓包）
    xunleiApi.refreshTokenProvider = { deviceId ->
        val acc = xunleiRepository.getAccount()
        if (acc == null || acc.refreshToken.isBlank()) null
        else xunleiApi.refreshToken(acc.refreshToken, deviceId, acc.authType)?.also { (at, nrt) ->
            xunleiRepository.updateTokens(at, nrt)
        }
    }
    // 网页登录的 captcha：本地 9 盐签名现换（快、后台可用），签名被拒才回退网页会话
    xunleiApi.webCaptchaRefresher = { deviceId, action ->
        xunleiRepository.refreshWebCaptcha(deviceId, action)
    }
    // 迅雷云盘浏览：点击已登录的迅雷卡片打开（access_token/设备指纹/captcha 从数据库读取）
    val xunleiCloudViewModel: XunleiCloudViewModel = viewModel(
        factory = XunleiCloudViewModel.Factory(
            xunleiApi,
            { xunleiRepository.getAccount()?.accessToken },
            { xunleiRepository.getAccount()?.deviceId },
            { xunleiRepository.getAccount()?.captchaToken },
            downloadManager
        )
    )
    // 百度网盘云盘浏览：点击已登录的百度卡片打开（cookie 从数据库读取）
    val baiduCloudViewModel: BaiduCloudViewModel = viewModel(
        factory = BaiduCloudViewModel.Factory(
            baiduApi,
            { baiduRepository.getAccount()?.cookie },
            downloadManager
        )
    )
    // 移动云盘浏览：点击已登录的 139 卡片打开（cookie 从数据库读取）
    val c139CloudViewModel: C139CloudViewModel = viewModel(
        factory = C139CloudViewModel.Factory(
            c139Api,
            { c139Repository.getAccount()?.cookie },
            downloadManager,
            loginState = c139LoginState
        )
    )
    // 123 云盘浏览：点击已登录的 123 卡片打开（token 从数据库读取）
    val pan123CloudViewModel: Pan123CloudViewModel = viewModel(
        factory = Pan123CloudViewModel.Factory(
            pan123Api,
            { pan123Repository.getAccount()?.accessToken },
            downloadManager,
            loginState = pan123LoginState
        )
    )
    val pan115CloudViewModel: Pan115CloudViewModel = viewModel(
        factory = Pan115CloudViewModel.Factory(
            pan115Api,
            { pan115Repository.getAccount()?.cookie },
            downloadManager,
            loginState = pan115LoginState
        )
    )
    // 光鸭云盘浏览：点击已登录的光鸭卡片打开（access token / 设备标识从数据库读取）
    val guangyaCloudViewModel: GuangYaCloudViewModel = viewModel(
        factory = GuangYaCloudViewModel.Factory(
            guangyaApi,
            guangyaRepository,
            downloadManager,
            loginState = guangyaLoginState
        )
    )
    // 蓝奏云优享版浏览：点击已登录的蓝奏优享卡片打开（appToken + uuid 从数据库读取）
    val ilanzouCloudViewModel: ILanzouCloudViewModel = viewModel(
        factory = ILanzouCloudViewModel.Factory(
            ilanzouApi,
            ilanzouRepository,
            downloadManager,
            loginState = ilanzouLoginState
        )
    )
    // 蓝奏云浏览：点击已登录的蓝奏云卡片打开（Cookie 从数据库读取）
    val lanzouCloudViewModel: LanzouCloudViewModel = viewModel(
        factory = LanzouCloudViewModel.Factory(
            lanzouApi,
            lanzouRepository,
            downloadManager,
            loginState = lanzouLoginState
        )
    )
    // 网盘空间详情：网盘页顶部「空间总览」展示 6 平台容量使用
    val driveQuotaViewModel: DriveQuotaViewModel = viewModel(
        factory = DriveQuotaViewModel.Factory(
            api, { repository.getAccount()?.cookie },
            ucApi, { ucRepository.getAccount()?.cookie },
            xunleiApi,
            { xunleiRepository.getAccount()?.accessToken },
            { xunleiRepository.getAccount()?.deviceId },
            { xunleiRepository.getAccount()?.captchaToken },
            baiduApi, { baiduRepository.getAccount()?.cookie },
            c139Api, { c139Repository.getAccount()?.cookie },
            pan123Api, { pan123Repository.getAccount()?.accessToken },
            pan115Api, { pan115Repository.getAccount()?.cookie },
            guangyaApi, { guangyaRepository.getAccount() },
            ilanzouApi, { ilanzouRepository.getAccount() }
        )
    )
    val xunleiResolveRepository = remember {
        XunleiResolveRepository(
            api = xunleiApi,
            accountProvider = { xunleiRepository.getAccount()?.accessToken },
            deviceIdProvider = { xunleiRepository.getAccount()?.deviceId },
            captchaProvider = { xunleiRepository.getAccount()?.captchaToken },
            // token 过期（含导入恢复后旧 token 过期）自动用 refresh_token 刷新并持久化
            refreshProvider = {
                val acc = xunleiRepository.getAccount()
                if (acc == null || acc.refreshToken.isBlank()) null
                else xunleiApi.refreshToken(acc.refreshToken, acc.deviceId, acc.authType)?.also { (at, nrt) ->
                    xunleiRepository.updateTokens(at, nrt)
                }
            }
        )
    }
    val baiduResolveRepository = remember {
        BaiduResolveRepository(baiduApi)
    }
    val c139ResolveRepository = remember {
        C139ResolveRepository(c139Api)
    }
    val pan123ResolveRepository = remember {
        Pan123ResolveRepository(
            api = pan123Api,
            tokenProvider = { pan123Repository.getAccount()?.accessToken }
        )
    }
    val pan115ResolveRepository = remember {
        Pan115ResolveRepository(pan115Api)
    }
    val guangyaResolveRepository = remember {
        GuangYaResolveRepository(
            api = guangyaApi,
            // 转存取链需要有效 access：用 ensureAccessToken（临近过期会先刷新）
            tokenProvider = { guangyaRepository.ensureAccessToken() }
        )
    }
    val lanzouResolveRepository = remember {
        LanzouResolveRepository(lanzouApi)
    }
    val ilanzouResolveRepository = remember {
        ILanzouResolveRepository(ilanzouApi, ilanzouRepository)
    }
    val githubApi = remember { GitHubApi(tokenProvider = { GitHubTokenStore.getToken(context) }) }
    // 视频解析账号：账号页「视频解析」区的登录态与账号管理（所有视频平台共用一张表、一个 Cookie）
    val videoAccountViewModel: VideoAccountViewModel = viewModel(
        factory = VideoAccountViewModel.Factory(context)
    )
    // 视频区需要的两份数据：各平台当前账号（决定「未登录 / 昵称 / 备注」）与全部账号（多账号计数、弹窗列表）
    val videoLoginState by videoAccountViewModel.loginState.collectAsState()
    val videoAccounts by videoAccountViewModel.accounts.collectAsState()

    // 视频解析仓库：解析页「视频解析」入口使用（与视频账号页共用同一份 Cookie 账号表；settings 只用于详细命名开关）
    val videoParseRepository = remember {
        VideoParseRepository(
            VideoAccountRepository(
                db.videoAccountDao()
            ),
            settings = settings
        )
    }

    val resolveViewModel: ResolveViewModel = viewModel(
        factory = ResolveViewModel.Factory(
            repository,
            QuarkResolveRepository(api),
            ucRepository,
            UCResolveRepository(ucApi),
            xunleiRepository,
            xunleiResolveRepository,
            baiduRepository,
            baiduResolveRepository,
            c139Repository,
            c139ResolveRepository,
            pan123Repository,
            pan123ResolveRepository,
            pan115Repository, pan115ResolveRepository,
            guangyaRepository, guangyaResolveRepository,
            ilanzouRepository, ilanzouResolveRepository,
            lanzouRepository, lanzouResolveRepository,
            downloadManager,
            db.bookmarkDao(), githubApi,
            mirrorPrefixProvider = { UpdateChecker.activeMirrorPrefix(settings.githubMirrorPrefix) },
            noSaveDownloadProvider = { settings.quarkNoSaveDownload },
            // 多账号下载 / 单文件多源分片（两个实验性开关）：实时读设置，改完立即生效
            multiAccountDownloadProvider = { settings.multiAccountDownload },
            // 用 multiSourceActive()：C2 依赖 C1，关掉 C1 后这里自动为 false
            multiSourceDownloadProvider = { settings.multiSourceActive() },
            // 详细文件命名：「全部下载」的文件夹名（开=平台_作者(@ID)_时间；关=作品标题）
            detailedNamingProvider = { settings.mediaNamingDetailed },
            // 批量下载是否新建文件夹（默认开=原有行为；关=平铺到默认目录）
            batchFolderProvider = { settings.batchDownloadFolderEnabled },
            // 视频解析仓库（抖音/小红书/快手/微博/AcFun/B站/Pixiv）
            videoParseRepository = videoParseRepository,
            // 解析历史（统一的解析记录表，视频 / 网盘 / GitHub）
            historyDao = db.historyDao()
        )
    )
    val downloadViewModel: DownloadViewModel = viewModel(
        factory = DownloadViewModel.Factory(downloadManager)
    )
    val bookmarkViewModel: BookmarkViewModel = viewModel(
        factory = BookmarkViewModel.Factory(db.bookmarkDao())
    )
    val historyViewModel: HistoryViewModel = viewModel(
        factory = HistoryViewModel.Factory(db.historyDao())
    )
    val quarkAccount by viewModel.quarkAccount.collectAsState()
    val ucAccount by ucViewModel.ucAccount.collectAsState()
    val xunleiAccount by xunleiViewModel.xunleiAccount.collectAsState()
    val baiduAccount by baiduViewModel.baiduAccount.collectAsState()
    val c139Account by c139ViewModel.c139Account.collectAsState()
    val pan123Account by pan123ViewModel.pan123Account.collectAsState()

    val pan115Account by pan115ViewModel.pan115Account.collectAsState()
    val guangyaAccount by guangyaViewModel.guangyaAccount.collectAsState()
    val ilanzouAccount by ilanzouViewModel.ilanzouAccount.collectAsState()
    val lanzouAccount by lanzouViewModel.lanzouAccount.collectAsState()
    // 首次下载引导：锁屏保持下载默认开启，但新用户未加入「忽略电池优化」白名单 →引导一次
    var showBatteryGuide by remember { mutableStateOf(false) }
    var batteryGuideShown by remember { mutableStateOf(false) }

    // 解析页发起下载后，自动切换到「下载」Tab
    LaunchedEffect(resolveViewModel.downloadStarted) {
        if (resolveViewModel.downloadStarted) {
            currentTab = MainTab.Download
            resolveViewModel.consumeDownloadStarted()
        }
    }

    // 首次下载任务启动：锁屏保持下载默认开启但未豁免电池优化 →引导一次。
    // 监听任务状态而非 downloadStarted，覆盖解析页/网盘页/手动添加等所有下载入口。
    LaunchedEffect(Unit) {
        downloadViewModel.tasks.collect { tasks ->
            if (!batteryGuideShown && tasks.any {
                    it.status == DownloadTaskEntity.STATUS_DOWNLOADING ||
                        it.status == DownloadTaskEntity.STATUS_PENDING
                }
            ) {
                batteryGuideShown = true
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (settings.keepDownloadWhenLocked &&
                    pm?.isIgnoringBatteryOptimizations(context.packageName) != true
                ) {
                    showBatteryGuide = true
                }
            }
        }
    }

    if (showGitHubTokenDialog) { GitHubTokenDialog(onDismiss = { showGitHubTokenDialog = false }, onChanged = { githubHasTokenState = it }) }

    // 首次启动引导页：全屏覆盖（优先级最高）
    if (showOnboarding) {
        OnboardingScreen(
            onFinish = {
                context.getSharedPreferences("yunx_prefs", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("onboarding_shown", true)
                    .apply()
                showOnboarding = false
            }
        )
        return
    }

    // 视频平台登录页：全屏覆盖（通用 WebView Cookie 登录页，按 platform 参数化）
    val videoLoginTarget = videoLoginPlatform
    if (videoLoginTarget != null) {
        VideoLoginScreen(
            platform = videoLoginTarget,
            viewModel = videoAccountViewModel,
            newAccount = videoLoginAsNewAccount,
            onBack = {
                videoLoginPlatform = null
                videoLoginAsNewAccount = false
            },
            // 保存成功后登录态 Flow 会自动刷新账号页，这里只需关掉登录页
            onSaved = {
                videoLoginPlatform = null
                videoLoginAsNewAccount = false
            }
        )
        return
    }

    // 在线预览页：全屏覆盖，优先级最高（打开即独占屏幕）
    val previewRequest by PreviewLauncher.request.collectAsState()
    if (previewRequest != null) {
        MediaPreviewScreen(
            request = previewRequest!!,
            onClose = { PreviewLauncher.dismiss() }
        )
        return
    }

    // 夸克登录页：全屏覆盖
    if (showQuarkLogin) {
        QuarkLoginScreen(
            viewModel = viewModel,
            onBack = { showQuarkLogin = false },
            onSaved = { showQuarkLogin = false }
        )
        return
    }

    // UC 登录页：全屏覆盖
    if (showUCLogin) {
        UCLoginScreen(
            viewModel = ucViewModel,
            onBack = { showUCLogin = false },
            onSaved = { showUCLogin = false }
        )
        return
    }

    // 迅雷登录页：全屏覆盖（账号+密码，可能触发短信验证）
    if (showXunleiLogin) {
        XunleiLoginScreen(
            viewModel = xunleiViewModel,
            onBack = { showXunleiLogin = false },
            onSaved = { showXunleiLogin = false },
            onVerify = { url, deviceId ->
                // 应用内验证：登录页让位，切到验证 WebView 全屏承载（不再跳外部浏览器）
                xunleiVerifyUrl = url
                xunleiVerifyDeviceId = deviceId
                showXunleiLogin = false
                showXunleiVerify = true
            },
            onWebLogin = { showXunleiLogin = false; showXunleiWebLogin = true }
        )
        return
    }

    // 迅雷验证页（应用内 WebView 承载验证面板）：全屏覆盖（兜底承载，核心验证仍走自有短信流）
    if (showXunleiVerify) {
        XunleiVerifyWebViewScreen(
            verifyUrl = xunleiVerifyUrl,
            deviceId = xunleiVerifyDeviceId,
            onResult = { success, _ ->
                showXunleiVerify = false
                showXunleiLogin = true // 回到登录页
                if (success) {
                    // 设备已验证受信任：自动重试密码登录（应直接成功并自动关闭登录页）
                    SnackbarController.show("验证完成，正在自动登录…")
                    xunleiViewModel.retryLoginAfterVerify()
                } else {
                    SnackbarController.show("验证未完成，请重试")
                }
            },
            onBack = {
                showXunleiVerify = false
                showXunleiLogin = true // 返回登录页短信步骤
            }
        )
        return
    }

    // 百度登录页：全屏覆盖（WebView 登录提取 Cookie）
    if (showBaiduLogin) {
        BaiduLoginScreen(
            viewModel = baiduViewModel,
            onBack = { showBaiduLogin = false },
            onSaved = { showBaiduLogin = false }
        )
        return
    }

    // 139 登录页：全屏覆盖（WebView 登录提取 Cookie）
    if (showC139Login) {
        C139LoginScreen(
            viewModel = c139ViewModel,
            onBack = { showC139Login = false },
            onSaved = { showC139Login = false }
        )
        return
    }

    // 123 登录页：全屏覆盖（账号+密码表单登录换 JWT）
    if (showPan123Login) {
        Pan123LoginScreen(
            viewModel = pan123ViewModel,
            onBack = { showPan123Login = false },
            onSaved = { showPan123Login = false }
        )
        return
    }

    // 115 登录页：全屏覆盖（WebView 打开官网登录，提取 115.com 域 Cookie）
    if (showPan115Login) {
        Pan115LoginScreen(
            viewModel = pan115ViewModel,
            onBack = { showPan115Login = false },
            onSaved = { showPan115Login = false }
        )
        return
    }

    // 光鸭登录页：全屏覆盖（账号密码登录）
    if (showGuangYaLogin) {
        GuangYaLoginScreen(
            viewModel = guangyaViewModel,
            onBack = { showGuangYaLogin = false },
            onSaved = { showGuangYaLogin = false }
        )
        return
    }

    // 蓝奏云优享版登录页：全屏覆盖（账号密码登录）
    if (showILanzouLogin) {
        ILanzouLoginScreen(
            viewModel = ilanzouViewModel,
            onBack = { showILanzouLogin = false },
            onSaved = { showILanzouLogin = false }
        )
        return
    }

    // 蓝奏云登录页：全屏覆盖（账号密码登录）
    if (showLanzouLogin) {
        LanzouLoginScreen(
            viewModel = lanzouViewModel,
            onBack = { showLanzouLogin = false },
            onSaved = { showLanzouLogin = false }
        )
        return
    }

    if (showXunleiWebLogin) {
        XunleiWebLoginScreen(xunleiViewModel, onBack = { showXunleiWebLogin = false }, onSaved = { showXunleiWebLogin = false })
        return
    }
    if (showGopeed) { DownloadEngineScreen(onBack = { showGopeed = false }); return }
    if (showAnnouncements) {
        AnnouncementScreen(announcementViewModel, onBack = { showAnnouncements = false }, initialDetailId = announcementDetailId)
        return
    }
    // 统一顶部栏：固定紧凑高度，不再使用可折叠大标题。
    // 保留 scrollBehavior，兼容各页面现有滚动实现。
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)

    // 全局 Snackbar 宿主（Material3，替换原 Toast 提示）
    val snackbarHostState = rememberGlobalSnackbarHostState()

    // 主框架与全屏覆盖层（关于页）放在同一 Box：覆盖层带过渡动画
    Box(modifier = Modifier.fillMaxSize()) {
    // 统一紧凑顶部栏（竖屏 / 横屏共用）
    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = {
                Text(
                    text = currentTab.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            actions = {
                // 公告源固定为官方 COS，永远可用，这里不再做「是否配置」判断。
                IconButton(onClick = { announcementDetailId = null; showAnnouncements = true }) {
                    androidx.compose.material3.BadgedBox(badge = {
                        if (unreadAnnouncementCount > 0) androidx.compose.material3.Badge { Text(unreadAnnouncementCount.toString()) }
                    }) {
                        Icon(Icons.Outlined.Campaign, contentDescription = "公告（$unreadAnnouncementCount 条未读）")
                    }
                }
                // 顶部栏只展示与当前页面直接相关的入口，避免解析页按钮过多。
                when (currentTab) {
                    MainTab.Resolve -> {
                        IconButton(onClick = { showPanSearch = true }) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = "聚合网盘搜索"
                            )
                        }
                        IconButton(onClick = { showBookmarks = true }) {
                            Icon(
                                Icons.Outlined.Bookmarks,
                                contentDescription = "收藏网盘链接"
                            )
                        }
                        IconButton(onClick = { showHistory = true }) {
                            Icon(
                                Icons.Outlined.History,
                                contentDescription = "解析历史"
                            )
                        }
                    }

                    MainTab.Download -> {
                        IconButton(onClick = { showDownloadHistory = true }) {
                            Icon(
                                Icons.Outlined.History,
                                contentDescription = "下载历史"
                            )
                        }
                    }

                    else -> Unit
                }
                // 账号页标题右上角：网盘列表排序 / 隐藏未登录
                // ★ 只在账号列表上显示：进了某个网盘的浏览子页时排序没有意义，
                //   由 DriveScreen 通过 onSubPageChange 通知本层隐藏。
                if (currentTab == MainTab.Drive && !driveSubPageOpen) {
                    IconButton(onClick = { showDriveSort = true }) {
                        Icon(
                            imageVector = Icons.Outlined.SwapVert,
                            contentDescription = "排序网盘"
                        )
                    }
                }
            },
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface
            )
        )
    }
    // Tab 内容区（竖屏 / 横屏共用）：每个页面独立保存状态，切换 Tab 再切回来不丢失；带 Material3 过渡动画（按 Tab 顺序决定方向）
    val tabContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = currentTab,
            transitionSpec = {
                // 根据 Tab 顺序决定滑动方向：向右切（新Tab在右边）→ 新页从右滑入；向左切反向
                val forward = targetState.ordinal > initialState.ordinal
                if (forward) {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 4 })
                        .togetherWith(fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 4 })
                } else {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { -it / 4 })
                        .togetherWith(fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { it / 4 })
                }
            },
            label = "mainTab"
        ) { tab ->
            saveableStateHolder.SaveableStateProvider(tab) {
                when (tab) {
                    MainTab.Resolve -> ResolveScreen(
                        scrollBehavior,
                        resolveViewModel,
                        quarkCloudViewModel,
                        xunleiCloudViewModel,
                        baiduCloudViewModel,
                        c139CloudViewModel,
                        ucCloudViewModel,
                        pan123CloudViewModel, pan115CloudViewModel, guangyaCloudViewModel,
                        bookmarkViewModel = bookmarkViewModel, onOpenBookmarks = { showBookmarks = true },
                        // 深链接 / 分享进来的链接：解析页填进输入框并自动发起解析
                        // 从解析历史点「重新解析」时优先使用历史里保存的链接与提取码
                        incomingLink = pendingHistoryLink ?: incomingLink,
                        incomingPwd = pendingHistoryPwd,
                        onIncomingLinkConsumed = {
                            if (pendingHistoryLink != null) {
                                pendingHistoryLink = null
                                pendingHistoryPwd = null
                            } else {
                                onIncomingLinkConsumed()
                            }
                        }
                    )
                    MainTab.Drive -> DriveScreen(
                        scrollBehavior = scrollBehavior,
                        quarkAccount = quarkAccount,
                        ucAccount = ucAccount,
                        xunleiAccount = xunleiAccount,
                        baiduAccount = baiduAccount,
                        c139Account = c139Account,
                        pan123Account = pan123Account,
                        pan115Account = pan115Account, guangyaAccount = guangyaAccount,
                        ilanzouAccount = ilanzouAccount, lanzouAccount = lanzouAccount,
                        quarkCloudViewModel = quarkCloudViewModel,
                        ucCloudViewModel = ucCloudViewModel,
                        xunleiCloudViewModel = xunleiCloudViewModel,
                        baiduCloudViewModel = baiduCloudViewModel,
                        c139CloudViewModel = c139CloudViewModel,
                        pan123CloudViewModel = pan123CloudViewModel,
                        pan115CloudViewModel = pan115CloudViewModel, guangyaCloudViewModel = guangyaCloudViewModel,
                        ilanzouCloudViewModel = ilanzouCloudViewModel, lanzouCloudViewModel = lanzouCloudViewModel,
                        onPan115Login = { showPan115Login = true },
                        onGuangYaLogin = { showGuangYaLogin = true },
                        onILanzouLogin = { showILanzouLogin = true },
                        onLanzouLogin = { showLanzouLogin = true },
                        multiAccountViewModel = multiAccountViewModel,
                        onAddAccount = { platform ->
                            // 「添加账号」：先清 WebView 登录态，再打上「新增」标记并打开该平台登录页
                            multiAccountViewModel.prepareAddAccount()
                            when (platform) {
                                DownloadPlatform.QUARK -> { viewModel.beginAddAccount(); showQuarkLogin = true }
                                DownloadPlatform.UC -> { ucViewModel.beginAddAccount(); showUCLogin = true }
                                DownloadPlatform.XUNLEI -> { xunleiViewModel.beginAddAccount(); showXunleiLogin = true }
                                DownloadPlatform.BAIDU -> { baiduViewModel.beginAddAccount(); showBaiduLogin = true }
                                DownloadPlatform.C139 -> { c139ViewModel.beginAddAccount(); showC139Login = true }
                                DownloadPlatform.PAN123 -> { pan123ViewModel.beginAddAccount(); showPan123Login = true }
                                DownloadPlatform.PAN115 -> { pan115ViewModel.beginAddAccount(); showPan115Login = true }
                                DownloadPlatform.GUANGYA -> { guangyaViewModel.beginAddAccount(); showGuangYaLogin = true }
                                DownloadPlatform.ILANZOU -> { ilanzouViewModel.beginAddAccount(); showILanzouLogin = true }
                                DownloadPlatform.LANZOU -> { lanzouViewModel.beginAddAccount(); showLanzouLogin = true }
                            }
                        },
                        githubHasToken = githubHasTokenState,
                        onGitHubTokenClick = { showGitHubTokenDialog = true },
                        onGitHubBrowseHome = { scope.launch {
                            val login = githubApi.getUserLogin()
                            if (!login.isNullOrBlank()) { resolveViewModel.startGitHubResolve(GitHubLinkType.Account(login)); currentTab = MainTab.Resolve }
                        } },
                        onGitHubClearToken = { GitHubTokenStore.setToken(context, null); githubHasTokenState = false },
                        driveQuotaViewModel = driveQuotaViewModel,
                        onQuarkLogin = { showQuarkLogin = true },
                        onDownloadStarted = { currentTab = MainTab.Download },
                        onUCLogin = { showUCLogin = true },
                        onXunleiLogin = { showXunleiLogin = true },
                        onBaiduLogin = { showBaiduLogin = true },
                        onC139Login = { showC139Login = true },
                        onPan123Login = { showPan123Login = true },
                        // 视频解析区：登录态 / 账号列表 / 登录与管理回调
                        videoLoginState = videoLoginState,
                        videoAccounts = videoAccounts,
                        onVideoLogin = { platform ->
                            videoLoginAsNewAccount = false
                            videoLoginPlatform = platform
                        },
                        onVideoAddAccount = { platform ->
                            videoLoginAsNewAccount = true
                            videoLoginPlatform = platform
                        },
                        onVideoSetPrimary = { platform, id -> videoAccountViewModel.setPrimary(platform, id) },
                        onVideoRename = { id, remark -> videoAccountViewModel.updateRemark(id, remark) },
                        onVideoRemove = { id -> videoAccountViewModel.remove(id) },
                        onVideoRemoveAll = { platform -> videoAccountViewModel.removeAll(platform) },
                        // 顶栏「排序」入口：弹窗、顺序与隐藏开关都由 DriveScreen 渲染
                        showSortDialog = showDriveSort,
                        onDismissSortDialog = { showDriveSort = false },
                        onSubPageChange = { driveSubPageOpen = it }
                    )
                    MainTab.Download -> DownloadScreen(
                        scrollBehavior,
                        downloadViewModel,
                        // 下载调试开关：开启后下载页长按任务可进「调试信息」页
                        downloadDebug = ThemeController.downloadDebug,
                        // 深链接进来的直链 / 磁力：预填「添加下载任务」弹窗，由用户确认后入队
                        incomingAddUrl = incomingAddUrl,
                        onIncomingAddUrlConsumed = onIncomingAddUrlConsumed
                    )
                    MainTab.Settings -> SettingsScreen(
                        scrollBehavior = scrollBehavior,
                        onThemeClick = { showTheme = true },
                        onAboutClick = { showAbout = true },
                        backupManager = backupManager,
                        onGopeedClick = { showGopeed = true },
                        onLinkOpenClick = { showLinkOpen = true },
                        onMultiAccountDownloadClick = { showMultiAccountDownload = true },
                        onConcurrencyChanged = { downloadManager.updateConcurrencyLimit() },
                        onCheckUpdate = {
                            SnackbarController.show("正在检查更新…")
                            scope.launch {
                                val result = UpdateChecker.fetchLatestRelease(
                                    includePrerelease = com.yunx.app.ui.theme.ThemeController.acceptPrereleaseUpdate
                                )
                                when (result) {
                                    is UpdateChecker.CheckResult.Success -> {
                                        val current = UpdateChecker.currentVersion(context)
                                        if (UpdateChecker.isNewer(result.release, context)) {
                                            pendingRelease = result.release
                                            showUpdateDialog = true
                                        } else {
                                            SnackbarController.show("当前已是最新版本 v$current")
                                        }
                                    }
                                    is UpdateChecker.CheckResult.Failure -> {
                                        SnackbarController.show("检查更新失败：${result.reason}")
                                    }
                                }
                            }
                        },
                        onDownloadUpdateApk = { url, name ->
                            scope.launch {
                                downloadManager.enqueue(url = url, fileName = name)
                                currentTab = MainTab.Download
                            }
                        }
                    )
                }
            }
        }
    }

    if (isLandscape) {
        // 横屏：左侧侧边导航栏（NavigationRail）+ 右侧顶栏 & 内容
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 竖屏由 Scaffold 提供主题背景；横屏手动布局需显式设置，否则露出窗口默认白色
                .background(MaterialTheme.colorScheme.background)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                MainNavigationRail(
                    currentTab = currentTab,
                    onTabSelected = { currentTab = it }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    topBarContent()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        tabContent()
                    }
                }
            }
            // 全局 Snackbar（横屏无底部栏，悬浮底部居中）
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    } else {
        // 竖屏：Scaffold + 底部导航栏
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = { topBarContent() },
            bottomBar = {
                ProvideAccessibilityVisual(
                    reduceTransparency = VisualAccessibilityState.reduceTransparency,
                    reduceMotion = VisualAccessibilityState.reduceMotion
                ) {
                    val activeTasks = remember(allDownloadTasks) {
                        allDownloadTasks.filter {
                            it.status == DownloadTaskEntity.STATUS_DOWNLOADING ||
                                it.status == DownloadTaskEntity.STATUS_PENDING
                        }
                    }
                    val totalSpeed = remember(activeTasks, allDownloadStats) {
                        activeTasks.sumOf { allDownloadStats[it.id]?.speed ?: 0L }
                    }
                    val overallProgress = remember(activeTasks) {
                        val known = activeTasks.filter { it.totalSize > 0L }
                        if (known.isEmpty()) null
                        else {
                            val dl = known.sumOf { it.downloadedSize }.toFloat()
                            val tot = known.sumOf { it.totalSize }.toFloat()
                            if (tot > 0f) (dl / tot).coerceIn(0f, 1f) else null
                        }
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ClipboardSmartCapsule(
                            detected = detectedClipLink,
                            onResolve = { item ->
                                dismissedClipText = item.rawText
                                detectedClipLink = null
                                currentTab = MainTab.Resolve
                                resolveViewModel.startResolve(item.rawText, null)
                            },
                            onDismiss = {
                                dismissedClipText = detectedClipLink?.rawText.orEmpty()
                                detectedClipLink = null
                            }
                        )
                        if (currentTab != MainTab.Download) {
                            FloatingDownloadCapsule(
                                activeCount = activeTasks.size,
                                totalSpeedBytesPerSec = totalSpeed,
                                overallProgress = overallProgress,
                                primaryFileName = activeTasks.firstOrNull()?.fileName.orEmpty(),
                                onOpenDownloads = { currentTab = MainTab.Download }
                            )
                        }
                        MainBottomBar(
                            currentTab = currentTab,
                            onTabSelected = { currentTab = it }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                tabContent()
            }
        }
    }

    // 关于云析：叠加覆盖层（淡入 + 轻微缩放过渡）
    AnimatedVisibility(
        visible = showAbout,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        AboutScreen(
            onBack = { showAbout = false },
            onPreviewOnboarding = {
                context.getSharedPreferences("yunx_prefs", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("onboarding_shown", false)
                    .apply()
                showAbout = false
                showOnboarding = true
            }
        )
    }

    // (「支持开发」覆盖层已随赞助功能一起删除)

    // 主题与外观：叠加覆盖层（淡入 + 轻微缩放过渡）
    AnimatedVisibility(
        visible = showTheme,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        ThemeScreen(
            onBack = { showTheme = false }
        )
    }

    // 链接唤起（深链接注册项）：叠加覆盖层
    AnimatedVisibility(
        visible = showLinkOpen,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        LinkOpenScreen(
            onBack = { showLinkOpen = false }
        )
    }

    // 多账号下载（两个实验性开关）：叠加覆盖层
    AnimatedVisibility(
        visible = showMultiAccountDownload,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        MultiAccountDownloadScreen(
            onBack = { showMultiAccountDownload = false }
        )
    }

    // 收藏网盘链接：叠加覆盖层（淡入 + 轻微缩放过渡）
    AnimatedVisibility(
        visible = showBookmarks,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        BookmarkScreen(
            viewModel = bookmarkViewModel,
            onBack = { showBookmarks = false },
            onResolve = { link, pwd ->
                showBookmarks = false
                currentTab = MainTab.Resolve
                GitHubLinkParser.parse(link)?.let { resolveViewModel.startGitHubResolve(it) } ?: resolveViewModel.startResolve(link, pwd)
            }
        )
    }
    AnimatedVisibility(
        visible = showDownloadHistory,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        DownloadHistoryScreen(viewModel = downloadViewModel, onBack = { showDownloadHistory = false })
    }

    // 解析历史（视频 / 网盘 / GitHub 解析记录）：叠加覆盖层
    AnimatedVisibility(
        visible = showHistory,
        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        HistoryScreen(
            viewModel = historyViewModel,
            bookmarkViewModel = bookmarkViewModel,
            onBack = { showHistory = false },
            onResolve = { item: HistoryEntity ->
                pendingHistoryLink = item.link
                pendingHistoryPwd = item.pwd
                showHistory = false
                currentTab = MainTab.Resolve
            }
        )
    }
    }

    // 首次下载引导：加入「忽略电池优化」白名单（锁屏保持下载生效的前提）
    if (showBatteryGuide) {
        AlertDialog(
            onDismissRequest = { showBatteryGuide = false },
            title = { Text("保持后台下载") },
            text = {
                Text(
                    text = "「锁屏后保持下载」已开启，但应用尚未加入「忽略电池优化」白名单，息屏后可能被系统中断下载。是否前往系统设置？",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatteryGuide = false
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    }
                ) { Text("前往设置") }
            },
            dismissButton = {
                TextButton(onClick = { showBatteryGuide = false }) { Text("暂不") }
            }
        )
    }

    popupAnnouncement?.let { announcement ->
        if (!showOnboarding && !showAnnouncements && !showUpdateDialog) {
            LaunchedEffect(announcement.id) { announcementViewModel.popupShown(announcement.id) }
            AnnouncementPopupDialog(announcement,
                onDetail = {
                    announcementViewModel.consumePopup()
                    announcementDetailId = announcement.id
                    showAnnouncements = true
                },
                onDismiss = { announcementViewModel.consumePopup() })
        }
    }

    // 发现新版本弹窗（覆盖在主页之上）
    pendingRelease?.let { release ->
        if (showUpdateDialog && !showOnboarding && !showAnnouncements) {
            LaunchedEffect(release.tagName, release.versionCode) {
                context.getSharedPreferences("yunx_prefs", android.content.Context.MODE_PRIVATE).edit()
                    .putString("notified_update", "${release.tagName}:${release.versionCode ?: 0}").apply()
            }
            UpdateDialog(
                currentVersion = UpdateChecker.currentVersion(context),
                release = release,
                onDownload = {
                    showUpdateDialog = false
                    val page = UpdateChecker.downloadPage(release)
                    if (page != null) {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(page))) }
                            .onFailure { SnackbarController.show("无法打开下载页面，请安装浏览器后重试") }
                    } else {
                        // GitHub APK assets retain the existing download path.
                        val apk = release.assets.firstOrNull { it.name.endsWith(".apk", true) }
                        if (apk != null) {
                            scope.launch {
                                downloadManager.enqueue(url = apk.downloadUrl, fileName = apk.name)
                                currentTab = MainTab.Download
                            }
                            SnackbarController.show("已加入下载，完成后点击「打开」即可安装")
                        } else {
                            SnackbarController.show("未找到 APK 下载链接")
                        }
                    }
                },
                onDownloadMirror = if (release.assets.any { it.name.endsWith(".apk", true) }) ({
                    showUpdateDialog = false
                    // 镜像站下载：GitHub 直连慢/失败时走国内加速镜像
                    val apk = release.assets.firstOrNull { it.name.endsWith(".apk", true) }
                    if (apk != null) {
                        scope.launch {
                            downloadManager.enqueue(url = UpdateChecker.mirrorUrl(apk.downloadUrl, UpdateChecker.activeMirrorPrefix(settings.githubMirrorPrefix)), fileName = apk.name)
                            currentTab = MainTab.Download
                        }
                        SnackbarController.show("已通过镜像站加入下载，完成后点击「打开」即可安装")
                    } else {
                        SnackbarController.show("未找到 APK 下载链接")
                    }
                }) else null,
                onLater = { showUpdateDialog = false },
                onIgnore = {
                    context.getSharedPreferences("yunx_prefs", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putString("ignored_version", release.tagName)
                        .apply()
                    showUpdateDialog = false
                }
            )
        }
        MobileDataDialogHost()
        if (showPanSearch) {
            PanSearchSheet(
                onDismiss = { showPanSearch = false },
                onSelectAndResolve = { text ->
                    currentTab = MainTab.Resolve
                    resolveViewModel.startResolve(text, null)
                }
            )
        }
    }
}

/**
 * 底部导航栏（竖屏）：4 个主 Tab（解析 / 网盘 / 下载 / 设置）。
 */
@Composable
private fun MainBottomBar(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ScrollEdgeFade(height = 10.dp)
        NavigationBar(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    variant = LiquidGlassVariant.Regular,
                    elevation = 10.dp
                ),
            containerColor = Color.Transparent,
            tonalElevation = 0.dp
        ) {
            MainTab.values().forEach { tab ->
                val selected = currentTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onTabSelected(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.title
                        )
                    },
                    label = {
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }
}

/**
 * 侧边导航栏（横屏）：同 4 个主 Tab，带精致右侧分割线与统一配色。
 */
@Composable
private fun MainNavigationRail(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit
) {
    Row {
        NavigationRail(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            MainTab.values().forEach { tab ->
                val selected = currentTab == tab
                NavigationRailItem(
                    selected = selected,
                    onClick = { onTabSelected(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.title
                        )
                    },
                    label = {
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    alwaysShowLabel = selected,
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
        VerticalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
    }
}
