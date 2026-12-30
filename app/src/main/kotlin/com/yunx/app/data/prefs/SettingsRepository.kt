package com.yunx.app.data.prefs

import android.content.Context
import com.yunx.app.data.download.DownloadPlatform
import com.yunx.app.data.download.ThreadTuner
import com.yunx.app.data.security.CredentialCipher
import com.yunx.app.data.security.PlaintextCredentialCipher

/**
 * 应用设置（SharedPreferences 持久化）。
 */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("yunx_settings", Context.MODE_PRIVATE)

    /**
     * 凭证通道（只有 WebDAV 密码在用）。
     *
     * ★ 必须是 [PlaintextCredentialCipher.shared] 这同一个实例，与网盘账号 / GitHub Token 口径一致
     *   （见 `CredentialCipher` 的注释：2026-10 起凭证一律明文存储，不做设备绑定加密）。
     */
    private val credentialCipher: CredentialCipher = PlaintextCredentialCipher.shared

    /** 下载线程数（通用/手动添加，分片并发数），默认 32，上限 512（真实并发另见 [MAX_DOWNLOAD_THREADS] 的说明） */
    var downloadThreads: Int
        get() = downloadThreadsFor(DownloadPlatform.GENERIC)
        set(value) = setDownloadThreads(DownloadPlatform.GENERIC, value)

    /**
     * 获取指定平台的下载线程数；迅雷固定 8，其余「用户设过的值 → 该平台的实测学习值 → 默认值」。
     *
     * 为什么学习值排在用户设置之后：用户一旦在设置里手调过，那就是他的明确意图，
     * 不能被历史实测顶掉；用户没动过这一项时，才用 [ThreadTuner] 从历史实测里学到的
     * 饱和线程数当起点 —— 网盘的每连接限速策略随时段/节点变，写死一个数必然有一半场景不合适。
     */
    fun downloadThreadsFor(platform: String): Int {
        if (platform == DownloadPlatform.XUNLEI) return XUNLEI_DOWNLOAD_THREADS
        val key = prefsKey(platform)
        if (prefs.contains(key)) {
            return prefs.getInt(key, DEFAULT_DOWNLOAD_THREADS).coerceIn(1, MAX_DOWNLOAD_THREADS)
        }
        val learned = learnedThreadsFor(platform)
        if (learned != null) return learned.coerceIn(1, MAX_DOWNLOAD_THREADS)
        // 还没学出结论：在探索档位间轮换，攒够两档实测才能比较出拐点（见 ThreadTuner.explore）
        return ThreadTuner.explore(threadSamplesFor(platform), DEFAULT_DOWNLOAD_THREADS, MAX_DOWNLOAD_THREADS)
    }

    /** 该平台上次实测推出的饱和线程数；没有足够样本时返回 null */
    fun learnedThreadsFor(platform: String): Int? =
        prefs.getInt(learnedThreadsKey(platform), 0).takeIf { it in 1..MAX_DOWNLOAD_THREADS }

    /** 该平台累积的实测样本（线程数 → 峰值吞吐），供设置页展示与排查 */
    private fun threadSamplesFor(platform: String): List<ThreadTuner.Sample> =
        ThreadTuner.decode(prefs.getString(threadSamplesKey(platform), null))

    /**
     * 记录一次「该平台用 [threads] 路并发跑出 [bytesPerSec] 峰值吞吐」的实测结果。
     *
     * 只累积样本、不直接改用户设置：样本够两档后由 [ThreadTuner.suggest] 推出饱和线程数，
     * 写进独立的 `learned_threads_*` 键，下次 [downloadThreadsFor] 在用户没手调过时采用它。
     */
    fun recordThreadSample(platform: String, threads: Int, bytesPerSec: Long) {
        if (threads < 1 || bytesPerSec <= 0L) return
        val merged = ThreadTuner.merge(threadSamplesFor(platform), threads, bytesPerSec)
        val editor = prefs.edit()
            .putString(threadSamplesKey(platform), ThreadTuner.encode(merged))
        ThreadTuner.suggest(merged)?.let { editor.putInt(learnedThreadsKey(platform), it) }
        editor.apply()
    }

    private fun learnedThreadsKey(platform: String): String =
        "learned_threads_${platform.ifBlank { DownloadPlatform.GENERIC }}"

    private fun threadSamplesKey(platform: String): String =
        "thread_samples_${platform.ifBlank { DownloadPlatform.GENERIC }}"

    /** 设置指定平台的下载线程数；迅雷不可修改（上限见 [MAX_DOWNLOAD_THREADS]） */
    fun setDownloadThreads(platform: String, value: Int) {
        if (platform == DownloadPlatform.XUNLEI) return
        prefs.edit().putInt(prefsKey(platform), value.coerceIn(1, MAX_DOWNLOAD_THREADS)).apply()
    }

    private fun prefsKey(platform: String): String =
        if (platform.isBlank() || platform == DownloadPlatform.GENERIC) "download_threads"
        else "download_threads_$platform"

    /** 自定义下载保存目录（SAF tree Uri，content://...）；null/空 = 系统默认 Download 目录 */
    var downloadDirUri: String?
        get() = prefs.getString("download_dir_uri", null)
        set(value) {
            prefs.edit().putString("download_dir_uri", value).apply()
        }

    /**
     * Gopeed 引擎的下载目录（**真实文件系统路径**，如 `/storage/emulated/0/Download/YunX`）；
     * 空 = 默认目录（公共 `Download` 根目录，与内置下载器同一口径，见 `StorageDirs`）。
     *
     * 为什么不复用 [downloadDirUri]：引擎是原生核心，写不了 SAF 的 `content://` 目录，只能拿真实路径。
     * 用户在设置里选目录时走 SAF（从 tree Uri 反解真实路径），反解不到才让他手输，见 Agent.md §3.33。
     */
    var engineDownloadDir: String
        get() = prefs.getString("engine_download_dir", "") ?: ""
        set(value) {
            prefs.edit().putString("engine_download_dir", value.trim()).apply()
        }

    /**
     * 最大同时下载任务数（默认 3，超出的任务排队等待）。
     *
     * ★ 这一个值**同时**管两条下载路径，改默认值时两边一起走：
     *   ① 内置分片下载器：`DownloadManager` 的并发闸门按它轮询等空位；
     *   ② Gopeed 引擎：引擎自己的调度器按配置顶层的 `maxRunning` 排队（见 `GopeedEngine`）。
     */
    var maxConcurrentDownloads: Int
        get() = prefs.getInt("max_concurrent_downloads", DEFAULT_MAX_CONCURRENT_DOWNLOADS)
        set(value) {
            prefs.edit().putInt("max_concurrent_downloads", value.coerceIn(1, 10)).apply()
        }

    /** 下载速度限制（字节/秒；0 = 不限速） */
    var downloadSpeedLimit: Long
        get() = prefs.getLong("download_speed_limit", 0L)
        set(value) {
            prefs.edit().putLong("download_speed_limit", value.coerceAtLeast(0L)).apply()
        }

    /** 下载失败后自动重试次数（默认 3，范围 0-10） */
    var downloadRetryCount: Int
        get() = prefs.getInt("download_retry_count", DEFAULT_DOWNLOAD_RETRY_COUNT)
        set(value) {
            prefs.edit().putInt("download_retry_count", value.coerceIn(0, 10)).apply()
        }

    /** 仅 Wi-Fi 下载：开启后移动网络不会开始/继续大文件下载，切回 Wi-Fi 自动续传。 */
    var wifiOnlyDownload: Boolean
        get() = prefs.getBoolean("wifi_only_download", false)
        set(value) {
            prefs.edit().putBoolean("wifi_only_download", value).apply()
        }

    /** 锁屏后保持下载：开启后下载时获取 WakeLock，并可引导加入「忽略电池优化」白名单（默认开启） */
    var keepDownloadWhenLocked: Boolean
        get() = prefs.getBoolean("keep_download_when_locked", true)
        set(value) {
            prefs.edit().putBoolean("keep_download_when_locked", value).apply()
        }

    /**
     * 详细文件命名：开启后视频/图集下载的文件名变成
     * `平台_作者(@ID)_标题_时间_类型_序号.扩展名`（见 `MediaNaming`），默认关闭（保持各平台原有命名）。
     */
    var mediaNamingDetailed: Boolean
        get() = prefs.getBoolean("media_naming_detailed", false)
        set(value) {
            prefs.edit().putBoolean("media_naming_detailed", value).apply()
        }

    /**
     * 批量下载是否新建文件夹（默认开启＝原有行为）。
     *
     * 开启时多文件下载按作品标题建子文件夹（详细命名开启时用 平台_作者(@ID)_时间），
     * 关闭后直接平铺到默认下载目录。
     */
    var batchDownloadFolderEnabled: Boolean
        get() = prefs.getBoolean("batch_download_folder_enabled", true)
        set(value) {
            prefs.edit().putBoolean("batch_download_folder_enabled", value).apply()
        }

    /**
     * 冷启动自动检查更新（默认开启）。
     *
     * 关掉后启动时不再请求更新信息（省一次后台请求，也照顾不想被打扰的场景）；
     * 设置页里的「检查更新」是手动入口，不受这个开关影响。
     */
    var autoCheckUpdate: Boolean
        get() = prefs.getBoolean("auto_check_update", true)
        set(value) {
            prefs.edit().putBoolean("auto_check_update", value).apply()
        }

    /** WebDAV 备份目录地址（如 `https://dav.example.com/dav/backup`；空 = 未配置） */
    var webDavUrl: String
        get() = prefs.getString("webdav_url", "") ?: ""
        set(value) {
            prefs.edit().putString("webdav_url", value.trim()).apply()
        }

    /** WebDAV 用户名 */
    var webDavUser: String
        get() = prefs.getString("webdav_user", "") ?: ""
        set(value) {
            prefs.edit().putString("webdav_user", value.trim()).apply()
        }

    /**
     * WebDAV 密码。
     *
     * ★ 走与网盘账号同一套凭证通道（[credentialCipher]）：本应用 2026-10 起凭证一律明文存储
     *   （Keystore 字段级加密出过「账号当场全丢」的事故，见 `CredentialCipher`），这里保持一致，
     *   不再单独加一层设备绑定加密。密码的实际保护来自：应用私有 prefs + 备份文件自身的口令加密
     *   （加密备份即使被拿走，没有口令也解不出内容）。
     */
    var webDavPassword: String
        get() = credentialCipher.decrypt(
            prefs.getString("webdav_password", "") ?: "", PURPOSE_WEBDAV
        )
        set(value) {
            prefs.edit().putString(
                "webdav_password", credentialCipher.encrypt(value, PURPOSE_WEBDAV)
            ).apply()
        }

    /** WebDAV 是否已配置完整（三项都非空）—— 决定设置页的备份/恢复入口是否可用 */
    val isWebDavConfigured: Boolean
        get() = webDavUrl.isNotBlank() && webDavUser.isNotBlank() && webDavPassword.isNotBlank()

    /** 通知栏进度样式：true=完整通知（进度条+下载速度）；false=仅显示通知（隐藏速度） */
    var notificationShowSpeed: Boolean
        get() = prefs.getBoolean("notification_show_speed", true)
        set(value) {
            prefs.edit().putBoolean("notification_show_speed", value).apply()
        }

    /**
     * 下载引擎：`ENGINE_BUILTIN`（默认，项目自带的 Kotlin 分片下载器）
     * 或 `ENGINE_GOPEED`（内置 Gopeed 引擎，需先在「下载引擎」页导入 AAR）。
     *
     * 取值非法（手改 prefs 等）时按内置下载器处理；引擎没就绪时 DownloadManager 也会自动回退，
     * 不会因为设置项把下载功能弄坏。
     */
    var downloadEngine: String
        get() = prefs.getString("download_engine", ENGINE_BUILTIN)?.takeIf {
            it == ENGINE_BUILTIN || it == ENGINE_GOPEED
        } ?: ENGINE_BUILTIN
        set(value) {
            prefs.edit().putString("download_engine", value).apply()
        }

    /**
     * 百度取流方式：
     * - [BAIDU_DOWNLOAD_MODE_CDN]：locatedownload 明文 CDN（默认，兼容性最好）；
     * - [BAIDU_DOWNLOAD_MODE_P2P]：Seed range_list + TPDATA（只下载，不做种/不上传）；
     *   未覆盖区间自动补 CDN，并强制使用内置下载器。
     *
     * 非法值回退 CDN，避免手改 prefs 后下载入口拿到空模式。
     */
    var baiduDownloadMode: String
        get() = prefs.getString("baidu_download_mode", BAIDU_DOWNLOAD_MODE_CDN)?.takeIf {
            it == BAIDU_DOWNLOAD_MODE_CDN || it == BAIDU_DOWNLOAD_MODE_P2P
        } ?: BAIDU_DOWNLOAD_MODE_CDN
        set(value) {
            prefs.edit().putString("baidu_download_mode", value).apply()
        }

    /**
     * 百度 P2P 低速节点切换窗口（秒）。
     *
     * 节点在该窗口内的平均速度低于 [baiduP2pSlowKbps] 就断开并换下一个节点；
     * 全部候选都失败时回退 CDN。默认 6 秒，限制 1..120 秒。
     */
    var baiduP2pSlowSeconds: Int
        get() = prefs.getInt("baidu_p2p_slow_seconds", 6).coerceIn(1, 120)
        set(value) {
            prefs.edit().putInt("baidu_p2p_slow_seconds", value.coerceIn(1, 120)).apply()
        }

    /** 百度 P2P 低速阈值（KiB/s）：窗口内平均速度低于该值就换节点。默认 128，允许 1..1048576。 */
    var baiduP2pSlowKbps: Int
        get() = prefs.getInt("baidu_p2p_slow_kbps", 128).coerceIn(1, 1_048_576)
        set(value) {
            prefs.edit().putInt("baidu_p2p_slow_kbps", value.coerceIn(1, 1_048_576)).apply()
        }

    /** 百度 P2P 最小切换分片（KiB）：小于该值的尾片不触发低速切换。默认 256，允许 0..4194304。 */
    var baiduP2pMinRemainKb: Int
        get() = prefs.getInt("baidu_p2p_min_remain_kb", 256).coerceIn(0, 4_194_304)
        set(value) {
            prefs.edit().putInt("baidu_p2p_min_remain_kb", value.coerceIn(0, 4_194_304)).apply()
        }

    /** 百度 P2P 并发分片数：默认 8，允许 1..32。 */
    var baiduP2pWorkers: Int
        get() = prefs.getInt("baidu_p2p_workers", 8).coerceIn(1, 32)
        set(value) {
            prefs.edit().putInt("baidu_p2p_workers", value.coerceIn(1, 32)).apply()
        }

    /** 夸克取链方式：true=免转存（直接换下载直链，不写入网盘，默认）；false=先转存到临时目录再取链 */
    var quarkNoSaveDownload: Boolean
        get() = prefs.getBoolean("quark_no_save_download", true)
        set(value) {
            prefs.edit().putBoolean("quark_no_save_download", value).apply()
        }

    /** 桌面图标样式：0=经典图标(icon)，1=新图标(icon2)；切换经 activity-alias 动态生效 */
    var appIconVariant: Int
        get() = prefs.getInt("app_icon_variant", 0)
        set(value) {
            prefs.edit().putInt("app_icon_variant", value.coerceIn(0, 1)).apply()
        }

    /** 文件名显示方式：false=单行跑马灯滚动（默认，保持原有观感），true=多行折行显示 */
    var fileNameMultiLine: Boolean
        get() = prefs.getBoolean("file_name_multi_line", false)
        set(value) {
            prefs.edit().putBoolean("file_name_multi_line", value).apply()
        }

    /**
     * 账号页网盘列表的顺序（平台 id 的列表），空 = 默认顺序。
     *
     * ★ 只存「用户排过的相对顺序」：以后新增平台不在这个列表里，由账号页按默认顺序补在末尾
     *   （见 `DriveScreen` 的排序归一化），所以加新网盘不需要迁移这个设置。
     */
    var driveAccountOrder: List<String>
        get() = prefs.getString("drive_account_order", "")
            .orEmpty()
            .split(',')
            .filter { it.isNotBlank() }
        set(value) {
            prefs.edit().putString("drive_account_order", value.joinToString(",")).apply()
        }

    /**
     * 账号页隐藏未登录的网盘（默认关）：开启后列表只保留已登录的账号。
     * 未登录的平台仍能在「排序」弹窗里看到并取消隐藏；GitHub 卡片不受影响
     * （它不是网盘，且是配置 Token 的唯一入口，见 `DriveScreen`）。
     */
    var hideUnloggedDrives: Boolean
        get() = prefs.getBoolean("hide_unlogged_drives", false)
        set(value) {
            prefs.edit().putBoolean("hide_unlogged_drives", value).apply()
        }

    /**
     * 列表缩略图：在网盘/分享文件列表里给图片显示小图（默认开启）。
     *
     * 关掉后**一个取图请求都不发**（不是加载完再隐藏）：缩略图要走各网盘接口或图床，
     * 流量与请求数都不该在用户不想看时白花。运行态见 `ThemeController.cloudThumbnails`。
     */
    var cloudThumbnails: Boolean
        get() = prefs.getBoolean("cloud_thumbnails", true)
        set(value) {
            prefs.edit().putBoolean("cloud_thumbnails", value).apply()
        }

    /** 自动识别剪贴板分享链接：关闭后完全不读取剪贴板（默认开启） */
    var clipboardSuggestEnabled: Boolean
        get() = prefs.getBoolean("clipboard_suggest_enabled", true)
        set(value) {
            prefs.edit().putBoolean("clipboard_suggest_enabled", value).apply()
        }

    /** 接受预发布版更新：检查更新时把 GitHub Pre-release 也算作新版本（默认关闭） */
    var acceptPrereleaseUpdate: Boolean
        get() = prefs.getBoolean("accept_prerelease_update", false)
        set(value) {
            prefs.edit().putBoolean("accept_prerelease_update", value).apply()
        }

    /**
     * 诊断模式（设置 → 关于云析 → 长按 → 开发调试）：默认关，开启后把 db / crypto / download /
     * webview / network / operation 六个模块的详细日志写进私有目录（见 `DiagnosticLog`）。
     * ★ 这里只存开关值，运行态由 `DiagnosticLog` 自己缓存（改完立刻生效，不必重启）。
     */
    var diagnosticMode: Boolean
        get() = prefs.getBoolean("diagnostic_mode", false)
        set(value) {
            prefs.edit().putBoolean("diagnostic_mode", value).apply()
        }



    /**
     * 下载调试（设置 → 关于云析 → 长按 → 开发调试）：默认关。
     * 开启后按下载任务记录事件流（主要变更节点 / 错误节点），下载页长按任务可进「调试信息」页查看并导出；
     * **关闭会清空全部日志**（见 `DownloadDebugLog`），所以设置页关开关前有二次确认弹窗。
     */
    var downloadDebug: Boolean
        get() = prefs.getBoolean("download_debug", false)
        set(value) {
            prefs.edit().putBoolean("download_debug", value).apply()
        }

    /**
     * 全量 SHA-256 校验（开发调试菜单，**默认关**）：开启后保存文件时顺带算出整文件摘要，
     * 写进下载调试日志（「全量校验」事件）。合并那一遍本来就在读所有字节，所以不额外读盘，只多一点 CPU。
     */
    var fullFileSha256: Boolean
        get() = prefs.getBoolean("download_full_sha256", false)
        set(value) {
            prefs.edit().putBoolean("download_full_sha256", value).apply()
        }

    /** 忽略 SSL 证书校验（抓包调试用，隐藏菜单开启；默认关闭） */
    var ignoreSslCert: Boolean
        get() = prefs.getBoolean("ignore_ssl_cert", false)
        set(value) {
            prefs.edit().putBoolean("ignore_ssl_cert", value).apply()
        }

    /** 百度网盘大文件限速提示：是否已选择「不再显示」 */
    var baiduLimitHintDismissed: Boolean
        get() = prefs.getBoolean("baidu_limit_hint_dismissed", false)
        set(value) {
            prefs.edit().putBoolean("baidu_limit_hint_dismissed", value).apply()
        }

    /**
     * 图集（多图结果）的展示方式：**true = 连续滚动（默认）**，false = 每 10 张一页 + 分页条。
     * 开关在「设置 → 主题与外观 → 图片展示」；只影响解析结果页的网格，不影响下载与文件命名。
     */
    var videoImageInfiniteScroll: Boolean
        get() = prefs.getBoolean("video_image_infinite_scroll", true)
        set(value) {
            prefs.edit().putBoolean("video_image_infinite_scroll", value).apply()
        }

    /** 深色模式：0=跟随系统，1=浅色，2=深色 */
    var darkMode: Int
        get() = prefs.getInt("dark_mode", 0)
        set(value) {
            prefs.edit().putInt("dark_mode", value.coerceIn(0, 2)).apply()
        }

    /** 主题色模式：0=动态色彩（Android12+ 壁纸取色，低版本回退默认蓝），1=默认蓝色，2=自定义种子色 */
    var themeColorMode: Int
        get() = prefs.getInt("theme_color_mode", 0)
        set(value) {
            prefs.edit().putInt("theme_color_mode", value.coerceIn(0, 2)).apply()
        }

    /** 自定义主题种子色（ARGB 值） */
    var themeSeedColor: Long
        get() = prefs.getLong("theme_seed_color", DEFAULT_SEED_COLOR)
        set(value) {
            prefs.edit().putLong("theme_seed_color", value).apply()
        }

    /**
     * 自定义 GitHub 下载镜像前缀（如 "https://gh.dpik.top/"）。
     * null/空字符串表示使用内置默认镜像（UpdateChecker.MIRROR_PREFIX）。
     */
    var githubMirrorPrefix: String?
        get() = prefs.getString("github_mirror_prefix", null)
        set(value) {
            prefs.edit().putString("github_mirror_prefix", value).apply()
        }

    /** 是否启用 HTTP 代理（默认关闭，直连） */
    var proxyEnabled: Boolean
        get() = prefs.getBoolean("proxy_enabled", false)
        set(value) {
            prefs.edit().putBoolean("proxy_enabled", value).apply()
        }

    /** 代理主机地址（如 "127.0.0.1"），空串表示未配置 */
    var proxyHost: String
        get() = prefs.getString("proxy_host", "") ?: ""
        set(value) {
            prefs.edit().putString("proxy_host", value).apply()
        }

    /** 代理端口（默认 7890，范围 1-65535） */
    var proxyPort: Int
        get() = prefs.getInt("proxy_port", DEFAULT_PROXY_PORT)
        set(value) {
            prefs.edit().putInt("proxy_port", value.coerceIn(1, 65535)).apply()
        }

    /**
     * 某个深链接注册项是否启用（默认开）。
     *
     * ★ 这里只存「用户意愿」，真正的生效方式是启停清单里对应的 activity-alias ——
     *   改完必须立刻调 [com.yunx.app.util.LinkOpener.apply]，否则要等下次启动才同步。
     */
    fun linkOpen(target: LinkOpenTarget): Boolean = prefs.getBoolean(target.prefKey, true)

    fun setLinkOpen(target: LinkOpenTarget, enabled: Boolean) {
        prefs.edit().putBoolean(target.prefKey, enabled).apply()
    }

    /**
     * 多账号下载（**实验性**，代号 C1）：默认关。
     *
     * 开启后，同一个网盘登录了多个账号时，批量下载会把每个文件轮换交给不同账号去取直链，
     * 绕开单账号的并发数 / 限速限制（每个文件仍只用一个账号下载）。
     * ★ 只有「账号列表里不止一个账号」的平台才有实际效果；开启前设置页有二次风险确认。
     */
    var multiAccountDownload: Boolean
        get() = prefs.getBoolean("multi_account_download", false)
        set(value) {
            prefs.edit().putBoolean("multi_account_download", value).apply()
        }

    /**
     * 单文件多源分片（**实验性**，代号 C2）：默认关，**依赖 [multiAccountDownload]**。
     *
     * 开启后，同一个文件用多个账号各取一条直链，分片轮流交给不同直链下载（真正提速单个大文件）。
     * 目前只覆盖夸克 / UC / 迅雷 / 百度；其他平台即使开着也退回单源。
     * ★ 关掉 C1 时必须一起关掉它（设置页与读取处都按「C1 关 ⇒ C2 无效」处理），
     *   否则会出现「多账号下载关了、单文件还在多账号取链」的不一致状态。
     */
    var multiSourceDownload: Boolean
        get() = prefs.getBoolean("multi_source_download", false)
        set(value) {
            prefs.edit().putBoolean("multi_source_download", value).apply()
        }

    /** C2 是否真正生效：开关开着且 C1 也开着（C2 依赖 C1，见 [multiSourceDownload]） */
    fun multiSourceActive(): Boolean = multiAccountDownload && multiSourceDownload

    /** 关闭 C1 时强制关掉 C2（C2 依赖 C1）：设置页切 C1 与读取端都用这一处口径 */
    fun disableMultiSource() {
        prefs.edit().putBoolean("multi_source_download", false).apply()
    }


    /** 移动数据下载前弹窗确认（默认开启，防止误消耗蜂窝流量） */
    var mobileDataConfirm: Boolean
        get() = prefs.getBoolean("mobile_data_confirm", true)
        set(value) { prefs.edit().putBoolean("mobile_data_confirm", value).apply() }

    /** 内置 DoH 模式：off / alidns / dnspod / cloudflare / custom */
    var dohMode: String
        get() = prefs.getString("doh_mode", com.yunx.app.data.network.DohDns.MODE_OFF)
            ?: com.yunx.app.data.network.DohDns.MODE_OFF
        set(value) { prefs.edit().putString("doh_mode", value).apply() }

    /** 自定义 DoH 端点 URL */
    var dohCustomUrl: String
        get() = prefs.getString("doh_custom_url", "").orEmpty()
        set(value) { prefs.edit().putString("doh_custom_url", value.trim()).apply() }

    /** 自定义 BT Tracker 列表（每行一条） */
    var btTrackers: String
        get() = prefs.getString("bt_trackers", DEFAULT_BT_TRACKERS).orEmpty()
        set(value) { prefs.edit().putString("bt_trackers", value.trim()).apply() }

    /** BT DHT 开关 */
    var btDhtEnabled: Boolean
        get() = prefs.getBoolean("bt_dht_enabled", true)
        set(value) { prefs.edit().putBoolean("bt_dht_enabled", value).apply() }

    /** 扩展网盘 NFD 兼容解析服务地址 */
    var customParserEndpoint: String
        get() = prefs.getString("custom_parser_endpoint", "").orEmpty()
        set(value) { prefs.edit().putString("custom_parser_endpoint", value.trim()).apply() }

    /** 用户自定义解析规则 JSON */
    var customParserRulesJson: String
        get() = prefs.getString("custom_parser_rules_json", "").orEmpty()
        set(value) { prefs.edit().putString("custom_parser_rules_json", value.trim()).apply() }

    /** 聚合网盘搜索 API 地址（兼容 PanSou） */
    var panSearchEndpoint: String
        get() = prefs.getString("pan_search_endpoint", "").orEmpty()
        set(value) { prefs.edit().putString("pan_search_endpoint", value.trim()).apply() }

    /** 无障碍：降低透明度（开启后 Liquid Glass 浮动层自动切换为纯色高对比基底） */
    var reduceTransparency: Boolean
        get() = prefs.getBoolean("a11y_reduce_transparency", false)
        set(value) { prefs.edit().putBoolean("a11y_reduce_transparency", value).apply() }

    /** 无障碍：减少动态效果（开启后关闭弹性缩放与胶囊过渡动画） */
    var reduceMotion: Boolean
        get() = prefs.getBoolean("a11y_reduce_motion", false)
        set(value) { prefs.edit().putBoolean("a11y_reduce_motion", value).apply() }

    /** 剪贴板灵动解析胶囊开关 */
    var clipboardCapsuleEnabled: Boolean
        get() = prefs.getBoolean("clipboard_capsule_enabled", true)
        set(value) { prefs.edit().putBoolean("clipboard_capsule_enabled", value).apply() }

    companion object {
        /**
         * 下载线程数默认值（用户没手调、也还没学到实测值时用）。
         *
         * ★ 2026-11-28 由 64 下调到 32，依据是两组实测（`.verify/probe6/ThreadSweep.kt`）：
         *  ① 单连接已饱和型（大厂 CDN 直链）：1 路 15.9 MiB/s、8 路 17.4 MiB/s（峰值）、
         *     32 路 16.5 MiB/s —— 拐点就在 8 路，再加线程只是白给服务端压力、招风控；
         *  ② 每连接限速型（网盘直链的常态）：1/2/4/8/16 路跑出 0.98/1.95/3.90/7.82/15.63 MiB/s，
         *     严格线性，32 路够跑满 250 Mbps 以上的家宽，再往上只剩风控与内存压力。
         * 真实在飞请求另受 MAX_INFLIGHT_CHUNKS（按堆预算推导，封顶 128）与 AdaptiveConnections 约束；
         * 单个平台的历史实测会通过 [ThreadTuner] 学到更贴合的档位，覆盖这个默认值。
         */
        const val DEFAULT_DOWNLOAD_THREADS = 32

        /** 下载引擎标识（[downloadEngine] 的取值）：内置 Kotlin 分片下载器 */
        const val ENGINE_BUILTIN = "builtin"

        /** 下载引擎标识：内置 Gopeed 引擎（gomobile 核心，需用户导入 AAR） */
        const val ENGINE_GOPEED = "gopeed"

        /** 百度 CDN 直链模式（settings 值与 [com.yunx.app.data.network.BaiduConstants] 对齐）。 */
        const val BAIDU_DOWNLOAD_MODE_CDN = "cdn"

        /** 百度 P2P 模式：只下载、不上传；固定内置下载器，节点未覆盖区间补 CDN。 */
        const val BAIDU_DOWNLOAD_MODE_P2P = "p2p"
        /**
         * 保留历史设置上限 512，避免丢失用户配置。
         * 内置引擎将该值视为自适应并发的上限，而非必须建立的连接数。
         * 真实在飞请求受全局堆预算及线程/TLS资源安全上限（128）约束；迅雷仍最多 8 路。
         * Gopeed 使用自身引擎的连接策略，不共享内置引擎的分片自适应实现。
         */
        const val MAX_DOWNLOAD_THREADS = 512
        const val XUNLEI_DOWNLOAD_THREADS = 8
        const val DEFAULT_MAX_CONCURRENT_DOWNLOADS = 3
        const val DEFAULT_DOWNLOAD_RETRY_COUNT = 3
        const val DEFAULT_PROXY_PORT = 7890

        /** 默认主题种子色：Material Blue（与内置默认方案一致） */
        const val DEFAULT_SEED_COLOR = 0xFF415F91L

        /** WebDAV 备份文件名：固定名字，配置好之后一键覆盖/一键取回，不需要用户记文件名 */
        const val WEBDAV_BACKUP_FILE = "yunx-auth-backup.json"

        /** WebDAV 密码的凭证用途（与其他凭证区分 AAD / 日志标注） */
        private const val PURPOSE_WEBDAV = "webdav_password"

        val DEFAULT_BT_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "https://tracker.tamersunion.org:443/announce"
        ).joinToString("\n")
    }
}
