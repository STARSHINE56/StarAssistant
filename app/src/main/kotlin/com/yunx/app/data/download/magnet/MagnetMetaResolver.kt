/*
 * YunX (云析) - A network drive share-link parser and high-speed downloader for Android.
 * Copyright (C) 2026 CYQawa
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.yunx.app.data.download.magnet

import android.util.Log
import com.yunx.app.data.download.MagnetLink
import com.yunx.app.data.network.HttpClients
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

/**
 * 磁力 → 种子元数据（名字 / 文件清单 / 总长）的**快速通道**。
 *
 * 背景：磁力链接本身只有 info hash，真正的种子名和文件列表要靠「拿到 info 字典」才有。两条路：
 * ① 让 Gopeed 引擎连 DHT/tracker 去 `ut_metadata` 拉 —— 权威，但要等连上做种者，热门种子几秒、
 *    冷门种子可能一直等不到（引擎会在完成前才回填名字，见 GopeedEngine.taskDetail 的注释）；
 * ② 从**公有种子缓存**按 info hash 直接取 `.torrent` —— 命中就是几百毫秒，不需要连任何节点。
 *
 * 这里实现的是 ②，只在「添加任务」界面做**预览增强**：取到了就把真实名字/文件数/总大小填进对话框，
 * 取不到（没缓存、站点挂了、网络不通）就静默返回 null，任务照旧交给引擎 —— 所以整条链路
 * 任何失败都不影响下载本身。
 *
 * 为什么只查这两个域名：itorrents 系列按 `/<hash>.torrent` 直接给原始种子字节。实测
 * ubuntu-24.04.3 种子 —— `itorrents.net` 直给 200 + `application/x-bittorrent`（约 3.5 秒），
 * `itorrents.org` 先回 301 再跳（OkHttp 自动跟随）。其它站点要么返回 HTML 中转页
 * （btcache/torrage），要么要过验证码，放进链路只会白等超时。
 */
object MagnetMetaResolver {

    private const val TAG = "MagnetMeta"

    /** 缓存站点返回的种子上限：真实种子远小于此值（ubuntu 的 484KB），超过按异常处理 */
    private const val MAX_TORRENT_BYTES = 4L * 1024 * 1024

    /** 单源超时：预览是「顺手取一下」，卡住 6 秒就该让用户继续操作 */
    private const val DEFAULT_TIMEOUT_MS = 6_000L

    /** 种子缓存站点（`%s` 处填 40 位大写 info hash），并行查询、谁先命中用谁 */
    private val CACHE_SOURCES = listOf(
        "https://itorrents.net/torrent/%s.torrent",
        "https://itorrents.org/torrent/%s.torrent"
    )

    /**
     * 进程内小缓存（按 info hash，最多 8 条）。
     * 实测一次命中要拉 484KB、耗时 4-6 秒（ubuntu 种子），而用户在对话框里来回改磁力、
     * 或者关掉再打开同名种子是很常见的操作 —— 没必要每次都重走一遍网络。
     * 用访问序 LinkedHashMap 而不是 android.util.LruCache，纯 JVM 逻辑，单测环境也能跑。
     */
    private val cache = object : LinkedHashMap<String, TorrentMeta>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TorrentMeta>): Boolean =
            size > 8
    }

    private const val USER_AGENT = "XingChen-Assistant/1.0 (Android)"

    /**
     * 按 info hash 取元数据；所有源都失败返回 null。
     * 必须在协程里调用（内部切到 IO，且是阻塞的 OkHttp 同步请求）。
     */
    suspend fun resolve(infoHashHex: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): TorrentMeta? =
        withContext(Dispatchers.IO) {
            val hash = infoHashHex.trim().uppercase(Locale.ROOT)
            if (hash.length != 40 || hash.any { it !in '0'..'9' && it !in 'A'..'F' }) return@withContext null
            synchronized(cache) { cache[hash] }?.let { return@withContext it }
            // 两个源并行查、命中即用：串行等前一个源失败/超时会平白多花一倍时间，
            // 而这段时间用户就盯着对话框里的转圈。
            val winner = CompletableDeferred<TorrentMeta?>()
            val pending = AtomicInteger(CACHE_SOURCES.size)
            supervisorScope {
                for (source in CACHE_SOURCES) {
                    launch {
                        val meta = runCatching { fetch(source.format(hash), hash, timeoutMs) }.getOrNull()
                        if (meta != null) {
                            winner.complete(meta)
                        } else if (pending.decrementAndGet() == 0) {
                            // 全部失败才算「没命中」：complete 是幂等的，先到者优先
                            winner.complete(null)
                        }
                    }
                }
                val meta = winner.await()
                if (meta != null) synchronized(cache) { cache[hash] = meta }
                // 已经拿到结果，另一个源还在传的种子字节立刻掐掉，别白耗流量
                coroutineContext.cancelChildren()
                if (meta == null) Log.d(TAG, "缓存未命中：$hash（交给引擎在 DHT 上解析）")
                meta
            }
        }

    /** 直接从磁力链接取元数据（内部会先把 base32 的 btih 归一化成 hex） */
    suspend fun resolveMagnet(magnetUrl: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): TorrentMeta? {
        val hash = MagnetLink.parse(magnetUrl)?.infoHashHex ?: return null
        return resolve(hash, timeoutMs)
    }

    private fun fetch(url: String, expectedHash: String, timeoutMs: Long): TorrentMeta? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        val call = HttpClients.apiClient().newCall(request)
        call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
        call.execute().use { response ->
            if (!response.isSuccessful) {
                Log.d(TAG, "缓存站点未命中：${response.code} $url")
                return null
            }
            val body = response.body ?: return null
            if (body.contentLength() > MAX_TORRENT_BYTES) return null
            val bytes = body.bytes()
            if (bytes.isEmpty() || bytes.size > MAX_TORRENT_BYTES) return null
            val meta = TorrentParser.parse(bytes) ?: return null
            // 缓存站点有按 hash 存错种子的历史（尤其是 DHT 上的二次索引）：hash 对不上就丢弃
            if (!meta.infoHashHex.equals(expectedHash, ignoreCase = true)) {
                Log.w(TAG, "缓存种子 info hash 不匹配：期望 $expectedHash 实际 ${meta.infoHashHex}")
                return null
            }
            Log.d(TAG, "元数据命中：${meta.name} files=${meta.entries.size} total=${meta.totalLength}")
            return meta
        }
    }
}
