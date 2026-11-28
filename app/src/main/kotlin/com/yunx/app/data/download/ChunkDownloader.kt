package com.yunx.app.data.download

import android.util.Log
import com.yunx.app.util.LogRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.random.Random
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlin.math.min

private const val TAG = "YunX-DL"

/** 分片下载单次失败后的瞬时 IO 重试次数 */
private const val CHUNK_RETRIES = 3
/** 当服务器忽略 Range（返回 200 整文件）时，对单分片重试 Range 的次数（指数退避后重发，CDN 负载下降后常能拿到 206） */
private const val RANGE_RETRIES = 4
/**
 * 写入不足（CDN 提前关流）后「立刻从断点续传」的最大连续次数。
 * 这类续传不消耗 [CHUNK_RETRIES]，但必须有硬上限：防止服务端每轮只吐几个字节时无限循环。
 */
private const val SHORT_SLICE_REISSUE_LIMIT = 8
/** 超长分片（历史脏数据/上次写到区间外）截断重下的最大次数 */
private const val TRUNCATE_HEAL_LIMIT = 3
/**
 * 慢连接抢占后「换连接续传」的最大连续次数。
 * 抢占本身不消耗 [CHUNK_RETRIES]（它不代表失败），但必须留一个硬上限：
 * 外层若持续置位抢占标志、而每次新连接都在 0 字节处被掐断，没有上限就会空转。
 * 外层自身的 PREEMPT_MAX 只有 3，这里的 16 只做兜底。
 */
private const val PREEMPT_REISSUE_LIMIT = 16
/**
 * 网络读缓冲：64KB。
 * 原为 256KB —— 每一路在飞分片各持一份，是「Java 堆被撑满」的主要来源之一
 * （在飞路数上限见 DownloadManager.MAX_INFLIGHT_CHUNKS）。
 * 网络读本身按 MTU 粒度返回，64KB 已足够摊掉 syscall 开销；与 HlsDownloader.COPY_BUFFER_SIZE 对齐。
 */
internal const val BUFFER_SIZE = 64 * 1024

private const val HEX_CHARS = "0123456789abcdef"

/** 摘要 → 小写十六进制（分片级校验用；避免 String.format 的逐字节开销） */
internal fun ByteArray.toHexDigest(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xFF
        sb.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0F])
    }
    return sb.toString()
}

/**
 * 分片下载结果（结构化）：
 * - OK            : 该分片已正确写入「预期字节数」；
 * - RANGE_IGNORED : 服务器忽略 Range（返回 200 整文件）——上层应回退单流整文件，**绝不为单分片下载整文件**；
 * - FAILED        : 结构性失败（非 206/200、HTML 广告页、写入字节数不足等）。
 */
enum class ChunkResult { OK, RANGE_IGNORED, FAILED }

internal class SourceChangedException(message: String) : IOException(message)
internal data class ResourceMetadata(val total: Long?, val etag: String, val lastModified: String)

/**
 * ★ 慢连接抢占信号（内部使用，永不外泄）。
 * DownloadManager 的看门狗发现某分片「已跑很久、剩余还不少、瞬时速度远低于同伴」时把 preempt 标志置位，
 * 本层读到就主动断开当前连接（`use` 关闭响应体即取消连接），**已写字节全部保留**，
 * 由重试循环立刻换一条新连接从 `partFile.length()` 续传。
 *
 * 为什么需要它：网盘 CDN 是**按连接**限速的，且单条连接可能落在慢节点上——真机日志（70.6MB 文件）实测
 * 多数连接 40~80KB/s，个别只有 3~7KB/s；慢分片若跑在主池的固定 256KB 块上，会独占最后一段，
 * 使总速在收尾时塌到 KB 级（64 路里 61 路空转 37 秒只等最后 500KB）。
 * 语义是「换连接」而不是「失败」，因此不退避、不判写入不足，也不改变 ChunkResult 的对外三态。
 */
private class PreemptedException : IOException("慢连接抢占")

/**
 * ★ 分片写入不足，但**已写字节全部有效并已落盘**（最常来自 CDN 提前结束响应流：
 * Content-Range 声明 N 字节，实际只吐出 M<N 就 EOF）。
 *
 * 语义是「换个连接接着写」而不是「失败」：下载循环收到它就从 `partFile.length()` 立刻续传，
 * 既不放空洞（不足的片绝不返回 OK），也不把已经写进去的 M 字节白扔。
 * 旧实现把它直接判成 [ChunkResult.FAILED]，上层只补传一轮就整任务失败——
 * 大文件分片多、连接更容易被中途掐断，于是表现为「大量丢片、反复重试下不来」。
 */
private class ShortSliceException(val written: Long, val expected: Long) :
    IOException("分片写入不足 written=$written 预期=$expected")

/**
 * OkHttp 分片下载器：
 * - Range 分片 + 多线程并行 + 断点续传；
 * - 服务器忽略 Range（200 整文件）时**不下载整文件**，交由上层回退单流；
 * - 写入后严格校验「已写字节 == 预期字节」，杜绝空洞文件（损坏）；
 * - 任务级取消：每个任务 OkHttp Call 统一登记，暂停/删除时主动 cancel() 立即中断阻塞 IO。
 */
class ChunkDownloader(private val clientProvider: () -> OkHttpClient) {
    /** 每次请求动态获取全局下载客户端（忽略 SSL 开关切换即时生效） */
    private val client get() = clientProvider()

    /** 任务 id → 该任务当前所有分片请求 */
    private val activeCalls = ConcurrentHashMap<Long, MutableSet<Call>>()

    /** 任务 id → 最近一次疑似临时直链失效的 HTTP 状态；由 DownloadManager 消费。 */
    private val sourceExpiryFailures = ConcurrentHashMap<Long, Int>()

    fun consumeSourceExpiryFailure(taskId: Long): Int? =
        sourceExpiryFailures.remove(taskId)

    internal fun hasSourceExpiryFailure(taskId: Long): Boolean = sourceExpiryFailures.containsKey(taskId)

    private fun markSourceExpiryFailure(taskId: Long, code: Int) {
        sourceExpiryFailures[taskId] = code
    }
    private fun newCallSet(): MutableSet<Call> =
        Collections.newSetFromMap(ConcurrentHashMap<Call, Boolean>())
    fun cancelCalls(taskId: Long) {
        val calls = synchronized(activeCalls) { activeCalls.remove(taskId)?.toList() }
        calls?.forEach { call -> runCatching { call.cancel() } }
    }

    /**
     * 分片 key → 该分片当前那条请求（key 形如 `"<taskId>:<chunkKey>"`）。
     *
     * ★ 为什么必须有它（2026-10-23 用户实测「点重连没用」）：抢占/重连原先只置位 [PreemptedException] 那套标志，
     *   而标志位是在**读循环里**检查的 —— 连接被 CDN 挂住时 `input.read()` 会一直阻塞到读超时，
     *   循环根本没机会跑，于是标志位形同虚设、界面看着就是「点了没反应」。
     *   真正生效的前提是**主动 cancel 这条调用**，让阻塞的 read 立刻抛 IOException。
     */
    private val activeChunkCalls = ConcurrentHashMap<String, Call>()

    /** 掐断某个在飞分片的连接（手动「重连」与看门狗抢占都走这里） */
    fun cancelChunkCall(taskId: Long, chunkKey: String) {
        activeChunkCalls.remove("$taskId:$chunkKey")?.let { call ->
            runCatching { call.cancel() }
        }
    }

    // ---------- 总大小探测 ----------

    suspend fun getTotalSize(url: String, headers: Map<String, String>): Long? =
        probeResource(url, headers)?.total

    internal suspend fun probeResource(url: String, headers: Map<String, String>): ResourceMetadata? =
        withContext(DownloadManager.chunkIoDispatcher) {
            probeResourceAttempt(url, headers, true) ?: probeResourceAttempt(url, headers, false)
        }

    private suspend fun probeResourceAttempt(url: String, headers: Map<String, String>, ranged: Boolean): ResourceMetadata? {
        val request = Request.Builder().url(url).apply {
            headers.filterKeys { !it.equals("Range", true) && !it.equals("If-Range", true) }.forEach { (k, v) -> header(k, v) }
            header("Accept-Encoding", "identity")
            if (ranged) header("Range", "bytes=0-0")
        }.get().build()
        val call = client.newCall(request)
        val parent = coroutineContext[Job]
        val monitor = monitorCall(call, parent, null)
        try {
            return call.execute().use { response ->
                if (!response.isSuccessful || response.header("Content-Type").orEmpty().contains("text/html", true)) return@use null
                val total = if (ranged) {
                    if (response.code != 206) return@use null
                    val range = HttpRangePolicy.parse(response.header("Content-Range")) ?: return@use null
                    if (range.start != 0L || range.end != 0L) return@use null
                    range.total
                } else {
                    if (response.code != 200) return@use null
                    response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
                }
                ResourceMetadata(total, response.header("ETag").orEmpty(), response.header("Last-Modified").orEmpty())
            }
        } catch (e: IOException) {
            if (parent?.isActive == false) throw CancellationException("下载被取消", e)
            return null
        } finally { monitor.cancel() }
    }

    /** Completion handlers alone do not interrupt a blocked read during cancellation. */
    private fun monitorCall(call: Call, parent: Job?, preempt: AtomicBoolean?): Job =
        CoroutineScope(Dispatchers.IO).launch {
            while (isActive) {
                if (parent?.isActive == false || preempt?.get() == true) { call.cancel(); break }
                delay(100)
            }
        }

    // ---------- 多源测速 ----------

    /**
     * 实测一条直链的吞吐（字节/秒），只读 [sampleBytes] 就断开。
     *
     * 用于多源分片的加权调度（见 [SourceQuality]）：网盘给非会员下发的限速节点常常慢一个数量级，
     * 而这类节点「首字节」并不慢（握手一样快），光测延迟判断不出来，必须真读一小段数据。
     *
     * 计时从**响应头到手**开始：分母不含 DNS/握手。握手开销对每条源都差不多，摊进去只会把
     * 快源与慢源的差距压小（实测 262KB 样本在含握手口径下 59KB/s、纯吞吐口径约 90KB/s）。
     *
     * 任何异常都返回 null —— 测速只是调度优化，不能因为它失败就影响下载本身。
     */
    suspend fun probeSpeed(
        url: String,
        headers: Map<String, String>,
        sampleBytes: Long = 128L * 1024,
        timeoutMs: Long = 3_000L
    ): Long? = withContext(DownloadManager.chunkIoDispatcher) {
        val request = Request.Builder().url(url).apply {
            headers.filterKeys { !it.equals("Range", true) && !it.equals("If-Range", true) }
                .forEach { (k, v) -> header(k, v) }
            header("Accept-Encoding", "identity")
            header("Range", "bytes=0-${sampleBytes - 1}")
        }.get().build()
        val call = client.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
            .newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                val startedAt = System.currentTimeMillis()
                val buffer = ByteArray(BUFFER_SIZE)
                var read = 0L
                body.byteStream().use { stream ->
                    while (read < sampleBytes) {
                        val want = min(buffer.size.toLong(), sampleBytes - read).toInt()
                        val n = stream.read(buffer, 0, want)
                        if (n <= 0) break
                        read += n
                    }
                }
                if (read <= 0) return@withContext null
                val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                read * 1000L / elapsed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.d(TAG, "probeSpeed: 测速失败 ${e.message}")
            null
        }
    }

    // ---------- 分片下载 ----------

    /**
     * 下载一个分片到 partFile（断点续传）。
     * - 瞬时 IO 异常：指数退避重试（CHUNK_RETRIES）；
     * - 服务器忽略 Range（RANGE_IGNORED）：退避后重发 Range 至多 RANGE_RETRIES 次，仍被忽略则返回
     *   RANGE_IGNORED 交由 DownloadManager 回退单流整文件（**全程不下载整文件**）；
     * - 写入后校验「已写字节 == 预期字节」，**不足时立刻从断点续传**（已写字节有效，
     *   见 [ShortSliceException]），连续多次仍不足才判失败（避免空洞文件 = 损坏）；
     * - 超长分片（历史脏数据）先截断重下，不直接把整片判死（否则合并校验永远不过）；
     * - 慢连接抢占（[preempt]）：置位即断开当前连接、保留已写字节，立刻换新连接续传（见 [PreemptedException]）。
     */
    suspend fun downloadChunk(
        taskId: Long,
        url: String,
        start: Long,
        end: Long,
        partFile: File,
        headers: Map<String, String>,
        /** 慢连接抢占标志（由 DownloadManager 看门狗置位）；null = 不抢占 */
        preempt: AtomicBoolean? = null,
        expectedTotal: Long? = null,
        expectedEtag: String? = null,
        onCongestion: ((Long) -> Unit)? = null,
        /**
         * 分片级校验用的摘要：非 null 时，本方法会把本次写入的字节增量喂进去。
         * 断点续传的**已有前缀由调用方预先喂好**（见 `DownloadManager.newPartDigest`），
         * 所以成功返回时该摘要是「整个 part 文件」的摘要，上层合并时逐片重算比对即可。
         */
        contentDigest: MessageDigest? = null,
        /** 调用方给这片起的名字（如 `m12` / `seg@1234` / `retry@1234`）：用于把这条请求登记进 [activeChunkCalls]，供「重连」主动掐断 */
        chunkKey: String = "",
        onBytes: suspend (Long) -> Unit
    ): ChunkResult = withContext(DownloadManager.chunkIoDispatcher) {
        // ★ 重试计数口径（2026-11-07 重做）：
        //   旧实现 `repeat(CHUNK_RETRIES + RANGE_RETRIES)` 把「慢连接抢占」也算一次尝试。
        //   弱网下 3 次抢占 + 4 次真实异常就把额度烧光 → 分片判死 → 上层只补传一轮 → 整任务失败重来，
        //   用户侧看到的就是「大文件反复丢片、根本下不下来」。
        //   现在只有「真实失败」（超时/断连/非 2xx/结构性错误）消耗额度；抢占与
        //   「写入不足后立刻续传」各自独立计数（都有硬上限，防死循环），不占额度。
        val maxAttempts = CHUNK_RETRIES + RANGE_RETRIES
        var attempt = 0
        var shortReissues = 0
        var truncateHeals = 0
        var preemptReissues = 0
        while (attempt < maxAttempts) {
            if (!isActive) throw CancellationException("下载被取消")
            val existing = partFile.length()
            val unknownTotal = end == Long.MAX_VALUE
            val expected = if (unknownTotal) -1L else end - start + 1
            // ★ 超长分片自愈：旧实现直接 FAILED，而补传的筛选条件是 `length < size`，
            //   永远跳过超长片 → 合并前 `sum == total` 必然不成立 → 任务卡在
            //   「文件大小校验失败」上无限重试（删任务才恢复）。这里截断重下。
            if (!unknownTotal && existing > expected) {
                if (truncateHeals++ >= TRUNCATE_HEAL_LIMIT) {
                    Log.w(TAG, "downloadChunk: task=$taskId 分片反复超长（已收 $existing > 预期 $expected），放弃该片")
                    return@withContext ChunkResult.FAILED
                }
                Log.w(TAG, "downloadChunk: task=$taskId 分片超长（已收 $existing > 预期 $expected），截断重下")
                runCatching { RandomAccessFile(partFile, "rw").use { it.setLength(0) } }
                if (partFile.length() > 0L) {
                    Log.w(TAG, "downloadChunk: task=$taskId 分片截断失败，按失败处理")
                    return@withContext ChunkResult.FAILED
                }
                continue
            }
            // 分片已完整（含断点续传）：直接成功
            if (!unknownTotal && existing == expected) return@withContext ChunkResult.OK

            val from = start + existing
            var preempted = false
            var shortSlice = false
            val res = try {
                doChunkAttempt(
                    taskId, url, from, end, unknownTotal, partFile, headers, chunkKey,
                    existing, preempt, expectedTotal, expectedEtag, onCongestion, contentDigest, onBytes
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: PreemptedException) {
                // ★ 慢连接抢占：已写字节保留，下一轮从 partFile.length() 续传；零退避立即换连接
                preempt?.set(false)
                preempted = true
                Log.w(TAG, "downloadChunk: task=$taskId 慢连接被抢占，换连接续传（已收 ${partFile.length()} 字节）")
                null
            } catch (e: ShortSliceException) {
                // ★ CDN 提前关流：已写字节全部有效，立刻从 partFile.length() 续传（不判死、不退避）
                shortSlice = true
                Log.w(TAG, "downloadChunk: task=$taskId 分片写入不足 written=${e.written} 预期=${e.expected}，" +
                    "从 ${partFile.length()} 字节续传（连续第 ${shortReissues + 1}/$SHORT_SLICE_REISSUE_LIMIT 次）")
                null
            } catch (e: SourceChangedException) {
                throw e
            } catch (e: IOException) {
                // ★ 抢占/「重连」把这条请求 cancel 了 → 阻塞中的 read 立刻抛 IOException。
                //   这正是「置位标志位」做不到的事（连接被挂住时读循环根本轮不到检查标志）。按「换连接」处理：
                //   清标志、不退避、立刻用新连接从已写字节续传；下面 when 分支会跳过退避（见 preempted）。
                if (preempt?.get() == true && isActive) {
                    preempt.set(false)
                    preempted = true
                    Log.w(TAG, "downloadChunk: task=$taskId 抢占生效（连接已掐断），换连接续传（已写 ${partFile.length()} 字节）")
                } else {
                    Log.w(TAG, "downloadChunk: task=$taskId 尝试${attempt + 1} IO异常: ${e.message}")
                    if (!isActive) throw CancellationException("下载被取消", e)
                    if (attempt >= 1 && DownloadFailurePolicy.isNetworkFailure(e)) {
                        onCongestion?.invoke(1000L)
                    }
                }
                // try/catch 整体是表达式：IOException 分支必须产出 ChunkResult?
                null
            }

            when (res) {
                ChunkResult.OK -> return@withContext ChunkResult.OK
                ChunkResult.FAILED -> return@withContext ChunkResult.FAILED
                ChunkResult.RANGE_IGNORED -> {
                    // ★ 不再在片内指数退避：退避期间占着信号量配额，所有分片周期性集体停顿 = "900KB 忽快忽慢"根源。
                    //   立即返回，由上层释放配额并领新片；只有「持续 RANGE_IGNORED」才由上层回退单流。
                    return@withContext ChunkResult.RANGE_IGNORED
                }
                null -> {
                    when {
                        // 抢占属于「换连接」：零退避、不消耗重试额度（但有独立硬上限防空转）
                        preempted -> {
                            if (++preemptReissues >= PREEMPT_REISSUE_LIMIT) {
                                Log.w(TAG, "downloadChunk: task=$taskId 连续抢占 $preemptReissues 次仍未推进，按失败处理")
                                return@withContext ChunkResult.FAILED
                            }
                        }
                        // 短写属于「服务端截断但数据有效」：零退避立刻续传，连续太多次才判死
                        // （每轮都退避反而把在飞路数拖成集体停顿，旧实现"900KB 忽快忽慢"就是这个）
                        shortSlice -> {
                            if (++shortReissues >= SHORT_SLICE_REISSUE_LIMIT) {
                                Log.w(TAG, "downloadChunk: task=$taskId 连续短写 $shortReissues 次仍不足，按失败处理")
                                return@withContext ChunkResult.FAILED
                            }
                        }
                        // 真实失败：消耗一次额度并指数退避
                        // ★ 加抖动（2026-10-25）：确定性退避下，几十路分片同时因网络抖动失败时
                        //   会在同一毫秒集体重试，人为制造流量尖峰——正是最容易触发服务端风控的模式。
                        else -> {
                            attempt++
                            if (attempt < maxAttempts) {
                                val base = (500L * attempt).coerceAtMost(3000)
                                delay(base / 2 + Random.nextLong(base / 2 + 1))
                            }
                        }
                    }
                }
            }
        }
        ChunkResult.FAILED
    }

    /** 单次分片请求（不重试）：成功/忽略Range/失败 三态；IO 异常向外抛出；被抢占抛 [PreemptedException] */
    private suspend fun doChunkAttempt(
        taskId: Long,
        url: String,
        from: Long,
        end: Long,
        unknownTotal: Boolean,
        partFile: File,
        headers: Map<String, String>,
        /** 分片 key（登记/摘除 [activeChunkCalls] 用，空 = 不登记） */
        chunkKey: String,
        existing: Long,
        preempt: AtomicBoolean?,
        expectedTotal: Long?,
        expectedEtag: String?,
        onCongestion: ((Long) -> Unit)?,
        contentDigest: MessageDigest?,
        onBytes: suspend (Long) -> Unit
    ): ChunkResult {
        val request = Request.Builder()
            .url(url)
            .apply { headers.filterKeys { !it.equals("Range", true) }.forEach { (k, v) -> header(k, v) }; header("Accept-Encoding", "identity") }
            .header("Range", if (unknownTotal) "bytes=$from-" else "bytes=$from-$end")
            .get().build()

        val call = client.newCall(request)
        val callSet = synchronized(activeCalls) {
            activeCalls.getOrPut(taskId) { newCallSet() }.also { it.add(call) }
        }
        // ★ 逐分片登记：抢占/「重连」据此主动掐断这条连接（只置标志位对挂住的连接无效）
        if (chunkKey.isNotBlank()) activeChunkCalls["$taskId:$chunkKey"] = call
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { call.cancel() }
        val monitor = monitorCall(call, coroutineContext[Job], preempt)
        try {
            return call.execute().use { response ->
                val statusCode = response.code
                if (statusCode == 429 || statusCode == 503) {
                    onCongestion?.invoke(TransferHttpPolicy.retryAfter(response.header("Retry-After")))
                    return@use ChunkResult.FAILED
                }
                val responseEtag = response.header("ETag")
                if (!expectedEtag.isNullOrBlank() && !responseEtag.isNullOrBlank() && expectedEtag != responseEtag) {
                    throw SourceChangedException("文件内容已发生变化，拒绝拼接旧分片")
                }
                if (DownloadSourceRefreshPolicy.isExpiredHttpStatus(statusCode)) {
                    markSourceExpiryFailure(taskId, statusCode)
                    Log.w(TAG, "downloadChunk: task=$taskId 临时直链可能失效 HTTP $statusCode")
                    return@use ChunkResult.FAILED
                }
                // 防盗链/过期回退页：记录后交由上层尝试重新取链
                // ★ 但 HTML 页也可能是**风控拦截**（国内网盘几乎不返回 429，而是 200 + 风控页），
                //   所以同时按拥塞处理，把并发减半。若真是直链过期，多减半一次无害；
                //   若是风控，能立刻降低强度，避免把惩罚期越拖越长（BaiduPCS-Go 实测的
                //   「几小时到几天接近 0 速」就是持续高并发撞风控的结果）。
                if (response.header("Content-Type").orEmpty().contains("text/html", ignoreCase = true)) {
                    markSourceExpiryFailure(taskId, statusCode)
                    onCongestion?.invoke(2_000L)
                    Log.w(TAG, "downloadChunk: task=$taskId 返回 text/html（疑似过期/风控页），终止并降速")
                    return@use ChunkResult.FAILED
                }
                when (val code = statusCode) {
                    206 -> {
                        val requestedEnd = if (unknownTotal) null else end
                        if (!HttpRangePolicy.matches(response.header("Content-Range"), from, requestedEnd)) {
                            Log.w(TAG, "downloadChunk: task=$taskId Content-Range 与请求不一致")
                            return@use ChunkResult.FAILED
                        }
                        val body = response.body ?: return@use ChunkResult.FAILED
                        val range = HttpRangePolicy.parse(response.header("Content-Range")) ?: return@use ChunkResult.FAILED
                        if (expectedTotal != null && range.total != null && range.total != expectedTotal) {
                            throw SourceChangedException("文件大小发生变化，拒绝续传")
                        }
                        val expected = range.end - range.start + 1
                        if (body.contentLength() >= 0 && body.contentLength() != expected) return@use ChunkResult.FAILED
                        // 写入分片，严格截断到预期区间
                        val written = writeSlice(body.byteStream(), partFile, existing, expected, preempt, contentDigest, onBytes)
                        // ★ 慢连接抢占：主动断开、保留已写字节（否则会被下面的「写入不足」误判为失败丢片）
                        if (preempt?.get() == true) throw PreemptedException()
                        // ★ 校验：206 也必须写满预期字节，否则绝不返回 OK（防空洞/损坏）。
                        //   但「不足」不等于「失败」：已写字节有效且已落盘，抛 [ShortSliceException]
                        //   让下载循环从 partFile.length() 立刻续传，而不是把整片丢弃重来。
                        if (written < expected) throw ShortSliceException(written, expected)
                        ChunkResult.OK
                    }
                    200 -> {
                        Log.w(TAG, "downloadChunk: task=$taskId Range 请求返回 200，拒绝按分片写入")
                        if (headers.keys.any { it.equals("If-Range", true) }) {
                            throw SourceChangedException("续传校验未通过，服务器返回整文件")
                        }
                        ChunkResult.RANGE_IGNORED
                    }
                    else -> {
                        Log.w(TAG, "downloadChunk: task=$taskId 非预期状态码 $code")
                        ChunkResult.FAILED
                    }
                }
            }
        } finally {
            // ★ 只摘除当前 Call；集合空了才移除映射，避免任务完成后留下空集合常驻（原实现只在 pause/remove 时清理）
            synchronized(activeCalls) {
                callSet.remove(call)
                if (callSet.isEmpty() && activeCalls[taskId] === callSet) activeCalls.remove(taskId)
            }
            // ★ 摘除逐分片登记（仅当仍指向本 Call）：否则旧 Call 常驻到任务结束，还可能把「重连」掐到过期连接上
            if (chunkKey.isNotBlank()) activeChunkCalls.remove("$taskId:$chunkKey", call)
            cancelHandle?.dispose()
            monitor.cancel()
        }
    }

    /** 把响应流写入 partFile（seek 到 existing），截断到 expected 字节；返回实际写入字节数 */
    private suspend fun writeSlice(
        input: java.io.InputStream,
        partFile: File,
        existing: Long,
        expected: Long,
        preempt: AtomicBoolean?,
        contentDigest: MessageDigest?,
        onBytes: suspend (Long) -> Unit
    ): Long {
        var written = 0L
        RandomAccessFile(partFile, "rw").use { raf ->
            raf.seek(existing)
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                // 服务器可能忽略 end 返回超量 body：严格截断，避免文件膨胀
                val allow = if (expected < 0) read.toLong() else min(read.toLong(), expected - written)
                if (allow <= 0) break
                raf.write(buffer, 0, allow.toInt())
                // ★ 分片级校验：写入多少就喂多少（不额外读盘）
                contentDigest?.update(buffer, 0, allow.toInt())
                written += allow
                onBytes(allow)
                // ★ 慢连接抢占：立即停止读取，已写字节保留（下次从 partFile.length() 续传）
                if (preempt?.get() == true) break
                if (expected >= 0 && written >= expected) break
            }
        }
        return written
    }

    // ---------- 单流整文件（回退） ----------

    suspend fun downloadFull(
        taskId: Long,
        url: String,
        partFile: File,
        headers: Map<String, String>,
        /** 已知总大小（字节）；-1/0 = 未知，不截断（流式场景） */
        total: Long = -1L,
        onBytes: suspend (Long) -> Unit
    ): Boolean = withContext(DownloadManager.chunkIoDispatcher) {
        // 完整 GET 的响应从字节 0 开始，必须丢弃任何旧前缀，禁止“旧前缀 + 完整响应”拼接损坏。
        val existing = 0L
        if (partFile.exists()) RandomAccessFile(partFile, "rw").use { it.setLength(0) }
        Log.d(TAG, "downloadFull: task=$taskId 完整下载 origin=${LogRedactor.url(url)} total=$total")
        val request = Request.Builder()
            .url(url)
            .apply { headers.forEach { (k, v) -> header(k, v) }; header("Accept-Encoding", "identity") }
            .get().build()
        val call = client.newCall(request)
        val callSet = synchronized(activeCalls) {
            activeCalls.getOrPut(taskId) { newCallSet() }.also { it.add(call) }
        }
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { call.cancel() }
        val monitor = monitorCall(call, coroutineContext[Job], null)
        try {
            call.execute().use { response ->
                val statusCode = response.code
                if (DownloadSourceRefreshPolicy.isExpiredHttpStatus(statusCode)) {
                    markSourceExpiryFailure(taskId, statusCode)
                    throw IllegalStateException("下载链接可能已失效 HTTP $statusCode")
                }
                // ★ 最终响应若是 HTML（防盗链/过期/错误页），直接失败，绝不存盘
                if (response.header("Content-Type").orEmpty().contains("text/html", ignoreCase = true)) {
                    markSourceExpiryFailure(taskId, statusCode)
                    Log.w(TAG, "downloadFull: task=$taskId 返回 text/html（疑似过期/防盗链/错误页），终止")
                    throw IllegalStateException("下载失败：链接已失效或需要 Referer（返回 HTML 页）")
                }
                if (statusCode != 200) throw IllegalStateException("完整下载响应异常 HTTP $statusCode")
                val body = response.body ?: return@use false
                if (total > 0 && body.contentLength() >= 0 && body.contentLength() != total) {
                    throw IllegalStateException("文件大小发生变化，拒绝保存可能损坏的文件")
                }
                // 已知总大小时写时硬截断：服务器多给/Content-Range 偏差的字节直接丢弃，文件永不膨胀
                val expected = if (total > 0) (total - existing).coerceAtLeast(0) else -1L
                var written = 0L
                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(existing)
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            val allow = if (expected < 0) read.toLong()
                            else min(read.toLong(), expected - written)
                            if (allow <= 0) break
                            raf.write(buffer, 0, allow.toInt())
                            written += allow
                            onBytes(allow)
                            if (expected >= 0 && written >= expected) break
                        }
                    }
                }
                // 已知总大小：落盘必须恰好达到 total，否则视为失败（防空洞/截断损坏）
                if (total > 0 && existing + written < total) {
                    Log.w(TAG, "downloadFull: task=$taskId 写入不足 written=${existing + written} 预期=$total")
                    return@use false
                }
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "downloadFull: task=$taskId IO异常: ${e.message}")
            if (!isActive) throw CancellationException("下载被取消", e)
            false
        } finally {
            // ★ 只摘除当前 Call；集合空了才移除映射，避免任务完成后留下空集合常驻（原实现只在 pause/remove 时清理）
            synchronized(activeCalls) {
                callSet.remove(call)
                if (callSet.isEmpty() && activeCalls[taskId] === callSet) activeCalls.remove(taskId)
            }
            cancelHandle?.dispose()
            monitor.cancel()
        }
    }

    /**
     * 流式合并分片到输出流（**边写边删**）。
     *
     * 旧实现先把分片合并成私有缓存里的完整副本、再由 DownloadSaver 复制到公共目录，
     * 峰值占用 3 份（分片 + 合并副本 + 公共副本），6GB 级文件在预留 2.4 倍空间的设备上仍 ENOSPC。
     * 现在直接写向最终目标：分片与目标同处一个存储卷，每片写完立即删除，
     * 峰值占用 ≈ 文件本身大小 + 一个分片。
     *
     * 代价（有意取舍）：合并中途失败（含用户暂停）时已写出的分片已被删除，
     * 下次恢复按磁盘真实长度重算进度并重下这部分，不会出现区间错位。
     *
     * @param onProgress 已合并字节数回调（每写完一个分片一次）：大文件合并耗时较长，
     *                   由调用方据此上报「合并中」进度，避免界面停在 100% 像卡死。
     * @return 实际写入的总字节数
     */
    suspend fun mergeChunksToStream(
        chunkFiles: List<File>,
        out: OutputStream,
        onProgress: ((Long) -> Unit)? = null,
        /**
         * 每读完一个分片回调它的 SHA-256（十六进制）：供「分片级校验」与下载时记录的摘要比对。
         * ★ 在**删除该分片之前**回调：校验失败会抛异常中断合并，此时后续分片还留着，便于恢复。
         */
        onPartDigest: ((File, String) -> Unit)? = null
    ): Long =
        withContext(DownloadManager.chunkIoDispatcher) {
            var total = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            chunkFiles.forEach { part ->
                // 分片级校验：读多少喂多少，与写入复用同一遍 IO，不额外读盘
                val digest = onPartDigest?.let { MessageDigest.getInstance("SHA-256") }
                FileInputStream(part).use { fis ->
                    while (true) {
                        // 阻塞式写入不响应协程取消，逐块自检：暂停/删除后最多再写一个缓冲块就退出，
                        // 避免"点停止/删除没反应"（幽灵任务）
                        if (!isActive) throw CancellationException("下载被取消")
                        val read = fis.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        digest?.update(buffer, 0, read)
                        total += read
                    }
                }
                if (digest != null) onPartDigest?.invoke(part, digest.digest().toHexDigest())
                // 该片已完整写入目标，立即释放分片空间（在 use 之后，确保 fd 已关闭）
                if (!part.delete()) Log.w(TAG, "mergeChunksToStream: 删除分片失败 $part")
                onProgress?.invoke(total)
            }
            out.flush()
            Log.d(TAG, "mergeChunksToStream: parts=${chunkFiles.size} bytes=$total")
            total
        }
}
