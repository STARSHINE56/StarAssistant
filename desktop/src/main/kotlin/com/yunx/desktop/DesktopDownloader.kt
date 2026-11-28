package com.yunx.desktop

import com.yunx.app.data.network.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicLong

/** 远端资源探测结果。 */
data class RemoteInfo(
    val url: String,
    val fileName: String,
    val totalSize: Long,
    val rangeSupported: Boolean
)

/** 下载进度快照，UI 每秒读一次即可。 */
data class TransferProgress(
    val downloaded: Long,
    val total: Long,
    val bytesPerSec: Long
) {
    val fraction: Float
        get() = if (total <= 0L) 0f else (downloaded.toDouble() / total).toFloat().coerceIn(0f, 1f)

    val remainSeconds: Long
        get() = if (bytesPerSec <= 0L || total <= 0L) -1L
        else ((total - downloaded).coerceAtLeast(0L)) / bytesPerSec
}

/**
 * 桌面版下载器：Range 分片并行写同一个文件，不再落 part 再合并，
 * 这样中断后已写入的字节天然可续（重新探测总长后按已知区间跳过）。
 */
class DesktopDownloader(
    private val client: OkHttpClient = HttpClients.downloadClient()
) {

    /** 探测总大小、是否支持 Range、以及服务端建议的文件名。 */
    suspend fun probe(url: String): RemoteInfo = withContext(Dispatchers.IO) {
        val headRequest = Request.Builder().url(url).get().header("Range", "bytes=0-0").build()
        client.newCall(headRequest).execute().use { response ->
            val contentRange = response.header("Content-Range")
            val total = contentRange?.substringAfterLast('/')?.toLongOrNull()
                ?: response.header("Content-Length")?.toLongOrNull()
                ?: -1L
            val rangeSupported = response.code == 206 && total > 0L
            val fileName = fileNameOf(url, response.header("Content-Disposition"))
            RemoteInfo(url, fileName, total, rangeSupported)
        }
    }

    /**
     * 下载到 [target]。cancel 回调返回 true 时尽快收手（已写入的字节保留）。
     */
    suspend fun download(
        url: String,
        target: File,
        threads: Int,
        onProgress: (TransferProgress) -> Unit,
        cancel: () -> Boolean = { false }
    ): File = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val info = probe(url)
        val total = info.totalSize
        val downloaded = AtomicLong(0L)
        val workerCount = if (!info.rangeSupported || total <= 0L) 1 else threads.coerceIn(1, 64)

        RandomAccessFile(target, "rw").use { file ->
            if (total > 0L) file.setLength(total)

            // 进度线程：每 300ms 推一次，速度按窗口差分算
            val reporter = Thread {
                var last = 0L
                var lastAt = System.currentTimeMillis()
                while (!Thread.currentThread().isInterrupted) {
                    Thread.sleep(300)
                    val now = System.currentTimeMillis()
                    val bytes = downloaded.get()
                    val elapsed = (now - lastAt).coerceAtLeast(1L)
                    val speed = (bytes - last) * 1000L / elapsed
                    last = bytes
                    lastAt = now
                    onProgress(TransferProgress(bytes, total, speed))
                    if (total > 0L && bytes >= total) break
                }
            }
            reporter.isDaemon = true
            reporter.start()

            try {
                if (workerCount == 1) {
                    streamSingle(url, file, downloaded, cancel)
                } else {
                    val chunk = (total + workerCount - 1) / workerCount
                    coroutineScope {
                        (0 until workerCount).map { index ->
                            async(Dispatchers.IO) {
                                val start = index * chunk
                                val end = minOf(start + chunk - 1, total - 1)
                                if (start > end) return@async
                                fetchRange(url, file, start, end, downloaded, cancel)
                            }
                        }.awaitAll()
                    }
                }
            } finally {
                reporter.interrupt()
            }
            onProgress(TransferProgress(downloaded.get(), total, 0L))
        }
        target
    }

    private fun streamSingle(url: String, file: RandomAccessFile, downloaded: AtomicLong, cancel: () -> Boolean) {
        client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body ?: error("响应为空")
            body.byteStream().use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                var position = 0L
                while (true) {
                    if (cancel()) return
                    val read = input.read(buffer)
                    if (read <= 0) break
                    file.seek(position)
                    file.write(buffer, 0, read)
                    position += read
                    downloaded.addAndGet(read.toLong())
                }
            }
        }
    }

    private fun fetchRange(
        url: String,
        file: RandomAccessFile,
        start: Long,
        end: Long,
        downloaded: AtomicLong,
        cancel: () -> Boolean
    ) {
        val request = Request.Builder().url(url).get().header("Range", "bytes=$start-$end").build()
        client.newCall(request).execute().use { response ->
            if (response.code != 206) error("分片请求被拒绝：HTTP ${response.code}")
            val body = response.body ?: error("响应为空")
            body.byteStream().use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                var position = start
                while (position <= end) {
                    if (cancel()) return
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), end - position + 1).toInt())
                    if (read <= 0) break
                    file.seek(position)
                    file.write(buffer, 0, read)
                    position += read
                    downloaded.addAndGet(read.toLong())
                }
            }
        }
    }

    private fun fileNameOf(url: String, disposition: String?): String {
        val fromHeader = disposition?.let { raw ->
            Regex("""filename\*=UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(raw)
                ?.groupValues?.get(1)
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                ?: Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
        }
        val candidate = fromHeader?.takeIf { it.isNotBlank() }
            ?: url.substringBefore('?').substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: "download.bin"
        return sanitize(candidate)
    }

    private fun sanitize(name: String): String {
        val cleaned = name.map { ch ->
            if (ch in "\\/:*?\"<>|" || ch.code < 32) '_' else ch
        }.joinToString("").trim().trimEnd('.')
        return cleaned.ifBlank { "download.bin" }.take(120)
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
