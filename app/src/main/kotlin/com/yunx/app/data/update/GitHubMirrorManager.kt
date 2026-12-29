package com.yunx.app.data.update

import android.util.Log
import com.yunx.app.data.network.HttpClients
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * GitHub 多镜像自动测速与故障切换管理器。
 *
 * 设计原则：
 * 1. 内置多条主流公共加速镜像，支持启动静默预热与设置页一键并发测速；
 * 2. 自动选择延迟最低的可用镜像，并在单节点失败时冷却并无缝切换到次优镜像；
 * 3. 用户显式配置自定义镜像前缀时始终优先使用用户设置；
 * 4. 全部网络调用与状态更新均线程安全，且不依赖 Android Context，便于纯 JVM 单测覆盖。
 */
object GitHubMirrorManager {

    private const val TAG = "StarAssistant-Mirror"

    /** 默认兜底镜像前缀（与历史 UpdateChecker.MIRROR_PREFIX 保持一致） */
    const val DEFAULT_MIRROR_PREFIX = "https://cdn.gh-proxy.org/"

    /** 探针目标：GitHub 公共轻量文件，用于验证镜像转发是否真正可用 */
    internal const val DEFAULT_PROBE_TARGET =
        "https://raw.githubusercontent.com/STARSHINE56/StarAssistant/main/README.md"

    /** 测速结果缓存有效期：10 分钟 */
    private const val CACHE_TTL_MS = 10 * 60 * 1000L

    /** 失败节点冷却时长：5 分钟 */
    private const val FAILURE_COOLDOWN_MS = 5 * 60 * 1000L

    /** 单次测速超时（毫秒） */
    private const val PROBE_TIMEOUT_MS = 3_500L

    data class MirrorNode(
        val name: String,
        val prefix: String
    )

    data class MirrorProbeResult(
        val node: MirrorNode,
        val available: Boolean,
        val latencyMs: Long? = null,
        val httpCode: Int? = null,
        val checkedAtMs: Long = System.currentTimeMillis()
    )

    /** 内置候选镜像列表（均统一以 `/` 结尾） */
    val builtInMirrors: List<MirrorNode> = listOf(
        MirrorNode("GH-Proxy CDN", "https://cdn.gh-proxy.org/"),
        MirrorNode("GH-Proxy 主线", "https://gh-proxy.com/"),
        MirrorNode("GHFast 加速", "https://ghfast.top/"),
        MirrorNode("GHProxy Net", "https://ghproxy.net/"),
        MirrorNode("Mirror GHProxy", "https://mirror.ghproxy.com/"),
        MirrorNode("GitMirror Hub", "https://hub.gitmirror.com/")
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var selectedPrefix: String = DEFAULT_MIRROR_PREFIX

    @Volatile
    private var lastBenchmarkedAtMs: Long = 0L

    private val failedUntilMs = ConcurrentHashMap<String, Long>()

    private val _probeResults = MutableStateFlow<List<MirrorProbeResult>>(
        builtInMirrors.map { MirrorProbeResult(node = it, available = true, latencyMs = null, checkedAtMs = 0L) }
    )
    val probeResults: StateFlow<List<MirrorProbeResult>> = _probeResults.asStateFlow()

    private val _activeMirror = MutableStateFlow(DEFAULT_MIRROR_PREFIX)
    val activeMirror: StateFlow<String> = _activeMirror.asStateFlow()

    private val _isProbing = MutableStateFlow(false)
    val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

    /** 规范化镜像前缀：去空白并确保以 `/` 结尾；非法则返回 null */
    fun normalizePrefix(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return if (clean.endsWith("/")) clean else "$clean/"
    }

    /**
     * 获取当前应使用的镜像前缀：
     * - 传入合法的 [customPrefix] 时直接采用；
     * - 否则优先返回测速选中的最快健康节点；若该节点处于冷却期则顺延到下一个未冷却节点。
     */
    fun currentPrefix(
        customPrefix: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        normalizePrefix(customPrefix)?.let { return it }
        val current = selectedPrefix
        if (!isCoolingDown(current, nowMs)) return current

        val rankedAvailable = _probeResults.value
            .filter { it.available && !isCoolingDown(it.node.prefix, nowMs) }
            .sortedBy { it.latencyMs ?: Long.MAX_VALUE }
            .firstOrNull()
            ?.node?.prefix

        if (rankedAvailable != null) {
            selectedPrefix = rankedAvailable
            _activeMirror.value = rankedAvailable
            return rankedAvailable
        }

        val fallback = builtInMirrors.firstOrNull { !isCoolingDown(it.prefix, nowMs) }?.prefix
            ?: DEFAULT_MIRROR_PREFIX
        selectedPrefix = fallback
        _activeMirror.value = fallback
        return fallback
    }

    /** 将原始 GitHub URL 拼接上指定或当前最优镜像前缀（防止重复拼接） */
    fun mirrorUrl(
        url: String,
        customPrefix: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val clean = url.trim()
        if (clean.isBlank()) return clean
        val prefix = currentPrefix(customPrefix, nowMs)
        if (clean.startsWith(prefix, ignoreCase = true)) return clean
        // 已包含内置任意镜像前缀时直接返回，避免双重套壳
        if (builtInMirrors.any { clean.startsWith(it.prefix, ignoreCase = true) }) return clean
        return prefix + clean
    }

    /**
     * 返回按优先级排序的下载候选链接列表：
     * 自定义镜像（若有）→ 测速最优及健康镜像（最多 3 个）→ 原始直连兜底。
     */
    fun candidateUrls(
        rawUrl: String,
        customPrefix: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return emptyList()
        val ordered = LinkedHashSet<String>()
        normalizePrefix(customPrefix)?.let { ordered.add(mirrorUrl(clean, it, nowMs)) }

        val ranked = _probeResults.value
            .filter { it.available && !isCoolingDown(it.node.prefix, nowMs) }
            .sortedBy { it.latencyMs ?: Long.MAX_VALUE }
            .map { it.node.prefix }

        if (ranked.isNotEmpty()) {
            ranked.take(3).forEach { prefix ->
                ordered.add(if (clean.startsWith(prefix, ignoreCase = true)) clean else prefix + clean)
            }
        } else {
            ordered.add(mirrorUrl(clean, null, nowMs))
        }
        ordered.add(clean)
        return ordered.toList()
    }

    /** 标记某镜像节点当前失败，使其冷却并自动切到下一个健康节点 */
    fun markFailed(prefix: String, nowMs: Long = System.currentTimeMillis()) {
        val normalized = normalizePrefix(prefix) ?: return
        failedUntilMs[normalized] = nowMs + FAILURE_COOLDOWN_MS
        if (selectedPrefix.equals(normalized, ignoreCase = true)) {
            currentPrefix(null, nowMs)
        }
    }

    /** 标记某镜像节点可用并可选更新其最近一次延迟 */
    fun markSuccess(prefix: String, latencyMs: Long? = null) {
        val normalized = normalizePrefix(prefix) ?: return
        failedUntilMs.remove(normalized)
        selectedPrefix = normalized
        _activeMirror.value = normalized
        if (latencyMs != null) {
            _probeResults.value = _probeResults.value.map { item ->
                if (item.node.prefix.equals(normalized, ignoreCase = true)) {
                    item.copy(available = true, latencyMs = latencyMs, checkedAtMs = System.currentTimeMillis())
                } else {
                    item
                }
            }
        }
    }

    /** 手动切换当前首选内置镜像 */
    fun selectMirror(prefix: String) {
        val normalized = normalizePrefix(prefix) ?: return
        failedUntilMs.remove(normalized)
        selectedPrefix = normalized
        _activeMirror.value = normalized
    }

    /** 应用启动后台静默预热，不阻塞主线程 */
    fun warmUpAsync() {
        scope.launch {
            runCatching { selectBestMirror(forceRefresh = false) }
                .onFailure { safeLogW("静默预热镜像失败：${it.message}") }
        }
    }

    /**
     * 并发测速所有候选镜像并自动切换到延迟最低的可用节点。
     * 缓存有效期内且 [forceRefresh] == false 时直接复用已有测速结果。
     */
    suspend fun selectBestMirror(
        forceRefresh: Boolean = false,
        mirrors: List<MirrorNode> = builtInMirrors,
        probeTarget: String = DEFAULT_PROBE_TARGET,
        client: OkHttpClient? = null,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ): List<MirrorProbeResult> = withContext(Dispatchers.IO) {
        val now = nowProvider()
        if (!forceRefresh && lastBenchmarkedAtMs > 0L && (now - lastBenchmarkedAtMs) < CACHE_TTL_MS) {
            return@withContext _probeResults.value
        }
        _isProbing.value = true
        try {
            val probeClient = (client ?: HttpClients.apiClient()).newBuilder()
                .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(PROBE_TIMEOUT_MS + 500L, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .build()

            val results = coroutineScope {
                mirrors.map { node ->
                    async(Dispatchers.IO) {
                        probeSingle(probeClient, node, probeTarget, nowProvider)
                    }
                }.awaitAll()
            }.sortedWith(
                compareByDescending<MirrorProbeResult> { it.available }
                    .thenBy { it.latencyMs ?: Long.MAX_VALUE }
            )

            _probeResults.value = results
            lastBenchmarkedAtMs = nowProvider()

            val best = results.firstOrNull { it.available }
            if (best != null) {
                failedUntilMs.remove(best.node.prefix)
                selectedPrefix = best.node.prefix
                _activeMirror.value = best.node.prefix
                safeLogD("镜像测速完成，当前最优：${best.node.name} (${best.latencyMs}ms)")
            } else {
                safeLogW("所有候选镜像测速均不可用，保留默认节点：$selectedPrefix")
            }
            results
        } finally {
            _isProbing.value = false
        }
    }

    private fun probeSingle(
        client: OkHttpClient,
        node: MirrorNode,
        probeTarget: String,
        nowProvider: () -> Long
    ): MirrorProbeResult {
        val normalized = normalizePrefix(node.prefix) ?: return MirrorProbeResult(
            node = node,
            available = false,
            checkedAtMs = nowProvider()
        )
        val probeUrl = if (probeTarget.startsWith("http://", true) || probeTarget.startsWith("https://", true)) {
            normalized + probeTarget
        } else {
            normalized + probeTarget.trimStart('/')
        }
        val start = System.nanoTime()
        return runCatching {
            val headReq = Request.Builder()
                .url(probeUrl)
                .head()
                .header("User-Agent", "XingChenAssistant")
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val elapsed = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                    return@use MirrorProbeResult(node, true, elapsed, resp.code, nowProvider())
                }
                if (resp.code == 405 || resp.code == 400) {
                    // 部分反代不支持 HEAD，回退轻量 Range GET
                    val getStart = System.nanoTime()
                    val getReq = Request.Builder()
                        .url(probeUrl)
                        .get()
                        .header("Range", "bytes=0-63")
                        .header("User-Agent", "XingChenAssistant")
                        .header("Cache-Control", "no-cache")
                        .build()
                    client.newCall(getReq).execute().use { getResp ->
                        val ok = getResp.isSuccessful || getResp.code == 206
                        val elapsed = ((System.nanoTime() - getStart) / 1_000_000L).coerceAtLeast(1L)
                        MirrorProbeResult(
                            node = node,
                            available = ok,
                            latencyMs = if (ok) elapsed else null,
                            httpCode = getResp.code,
                            checkedAtMs = nowProvider()
                        )
                    }
                } else {
                    MirrorProbeResult(node, false, null, resp.code, nowProvider())
                }
            }
        }.getOrElse {
            MirrorProbeResult(node, false, null, null, nowProvider())
        }
    }

    private fun isCoolingDown(prefix: String, nowMs: Long): Boolean {
        val until = failedUntilMs[prefix] ?: return false
        if (nowMs >= until) {
            failedUntilMs.remove(prefix)
            return false
        }
        return true
    }

    /** 仅用于单元测试重置内部状态 */
    internal fun resetForTest() {
        selectedPrefix = DEFAULT_MIRROR_PREFIX
        lastBenchmarkedAtMs = 0L
        failedUntilMs.clear()
        _activeMirror.value = DEFAULT_MIRROR_PREFIX
        _probeResults.value = builtInMirrors.map {
            MirrorProbeResult(node = it, available = true, latencyMs = null, checkedAtMs = 0L)
        }
        _isProbing.value = false
    }

    private fun safeLogD(msg: String) {
        runCatching { Log.d(TAG, msg) }
    }

    private fun safeLogW(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }
}
