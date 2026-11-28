package com.yunx.desktop

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.yunx.app.data.download.MagnetLink
import com.yunx.app.data.download.magnet.MagnetMetaResolver
import com.yunx.app.data.download.magnet.TorrentMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser

private fun humanSize(bytes: Long): String {
    if (bytes <= 0L) return "未知"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return if (index == 0) "${bytes} B" else String.format("%.1f %s", value, units[index])
}

private fun humanSpeed(bytesPerSec: Long): String =
    if (bytesPerSec <= 0L) "0 B/s" else "${humanSize(bytesPerSec)}/s"

private fun humanRemain(seconds: Long): String {
    if (seconds < 0) return "--"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "${h}小时${m}分" else if (m > 0) "${m}分${s}秒" else "${s}秒"
}

/** 磁力解析结果在界面上的展示模型。 */
private data class MagnetPreview(
    val infoHash: String,
    val meta: TorrentMeta?
)

fun main() = application {
    val state = rememberWindowState(width = 960.dp, height = 680.dp)
    Window(onCloseRequest = ::exitApplication, state = state, title = "星辰助手 · 桌面版") {
        MaterialTheme(colorScheme = darkColorScheme()) {
            Surface(modifier = Modifier.fillMaxSize()) {
                DownloaderScreen()
            }
        }
    }
}

@Composable
private fun DownloaderScreen() {
    val scope = rememberCoroutineScope()
    val downloader = remember { DesktopDownloader() }

    var link by remember { mutableStateOf("") }
    var magnet by remember { mutableStateOf<MagnetPreview?>(null) }
    var remote by remember { mutableStateOf<RemoteInfo?>(null) }
    var saveDir by remember { mutableStateOf(defaultSaveDir()) }
    var threads by remember { mutableStateOf(16) }
    var progress by remember { mutableStateOf<TransferProgress?>(null) }
    var running by remember { mutableStateOf(false) }
    var cancelFlag by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("粘贴直链、磁力链接或 .torrent，点「识别」看能不能下") }
    val logs = remember { mutableStateListOf<String>() }

    fun log(text: String) {
        logs.add(text)
        if (logs.size > 200) logs.removeAt(0)
        status = text
    }

    fun detect() {
        val raw = link.trim()
        if (raw.isEmpty()) {
            status = "先把链接粘进来"
            return
        }
        magnet = null
        remote = null
        if (MagnetLink.isMagnet(raw)) {
            val hash = MagnetLink.infoHash(raw)
            log("识别到磁力链接，info hash = ${hash.ifEmpty { "（解析不出来）" }}")
            scope.launch {
                status = "正在向缓存站点取种子元数据（最多 6 秒）…"
                val meta = withContext(Dispatchers.IO) { MagnetMetaResolver.resolveMagnet(raw) }
                magnet = MagnetPreview(hash, meta)
                status = if (meta == null) {
                    "没取到种子元数据：这条磁力仍然有效，但桌面版还没有内置 BT 引擎，无法下载"
                } else {
                    "已取到种子：${meta.name}（${meta.entries.size} 个文件，共 ${humanSize(meta.totalLength)}）"
                }
            }
        } else if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            scope.launch {
                status = "正在探测文件大小…"
                val result = runCatching { withContext(Dispatchers.IO) { downloader.probe(raw) } }
                result.onSuccess {
                    remote = it
                    status = "可以下载：${it.fileName}（${humanSize(it.totalSize)}，" +
                        if (it.rangeSupported) "支持多线程" else "不支持 Range，只能单线程" + "）"
                }.onFailure { log("探测失败：${it.message}") }
            }
        } else {
            status = "这串东西既不是磁力也不是 http(s) 直链；分享链接解析（夸克/UC/百度等）在下一版接"
        }
    }

    fun start() {
        val info = remote
        if (info == null) {
            status = "先识别一个可下载的直链"
            return
        }
        running = true
        cancelFlag = false
        scope.launch {
            val target = File(saveDir, info.fileName)
            log("开始下载 → ${target.absolutePath}（${if (info.rangeSupported) "$threads 线程" else "单线程"}）")
            runCatching {
                downloader.download(
                    url = info.url,
                    target = target,
                    threads = threads,
                    onProgress = { progress = it },
                    cancel = { cancelFlag }
                )
            }.onSuccess {
                log("下载完成：${it.absolutePath}（${humanSize(it.length())}）")
            }.onFailure {
                log("下载中断：${it.message ?: it::class.simpleName}")
            }
            running = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        Text("星辰助手 · 桌面版", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "磁力种子元数据预览 + 直链多线程下载。分享链接解析与网盘管理随后按平台接入。",
            fontSize = 12.sp,
            color = Color(0xFF9E9E9E)
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = link,
            onValueChange = { link = it; magnet = null; remote = null },
            label = { Text("直链 / 磁力链接") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { detect() }, enabled = !running) { Text("识别") }
            Spacer(Modifier.width(10.dp))
            Button(onClick = { start() }, enabled = !running && remote != null) { Text("开始下载") }
            Spacer(Modifier.width(10.dp))
            TextButton(onClick = { if (running) { cancelFlag = true; status = "正在停止…" } }, enabled = running) {
                Text("停止")
            }
            Spacer(Modifier.width(16.dp))
            Text("线程", fontSize = 12.sp, color = Color(0xFF9E9E9E))
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(
                value = threads.toString(),
                onValueChange = { text -> text.toIntOrNull()?.let { threads = it.coerceIn(1, 64) } },
                singleLine = true,
                modifier = Modifier.width(84.dp)
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("保存到", fontSize = 12.sp, color = Color(0xFF9E9E9E))
            Spacer(Modifier.width(8.dp))
            Text(saveDir, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { pickDirectory()?.let { saveDir = it } }) { Text("选择目录") }
            TextButton(onClick = { saveDir = defaultSaveDir() }) { Text("默认") }
        }

        Spacer(Modifier.height(14.dp))
        ProgressBar(progress)
        Spacer(Modifier.height(6.dp))
        val p = progress
        Text(
            if (p == null) "—" else
                "${humanSize(p.downloaded)} / ${humanSize(p.total)} · ${humanSpeed(p.bytesPerSec)} · 剩余 ${humanRemain(p.remainSeconds)}",
            fontSize = 12.sp,
            color = Color(0xFFB0BEC5)
        )

        Spacer(Modifier.height(16.dp))
        Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            magnet?.let { MagnetCard(it) }
            remote?.let { RemoteCard(it) }
            if (logs.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("日志", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                logs.asReversed().forEach { line ->
                    Text("· $line", fontSize = 11.sp, color = Color(0xFF90A4AE))
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(status, fontSize = 12.sp, color = Color(0xFF80CBC4))
    }
}

@Composable
private fun ProgressBar(progress: TransferProgress?) {
    val fraction = progress?.fraction ?: 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .background(Color(0xFF263238), RoundedCornerShape(4.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(8.dp)
                .background(Color(0xFF4DB6AC), RoundedCornerShape(4.dp))
        )
    }
}

@Composable
private fun MagnetCard(preview: MagnetPreview) {
    Surface(color = Color(0xFF1E272C), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("磁力链接", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text("info hash：${preview.infoHash.ifEmpty { "无法解析" }}", fontSize = 11.sp, color = Color(0xFF90A4AE))
            val meta = preview.meta
            if (meta == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "没有取到种子元数据。桌面版暂未内置 BT 引擎，磁力本身的下载要等后续版本接入。",
                    fontSize = 11.sp,
                    color = Color(0xFFFFAB91)
                )
            } else {
                Spacer(Modifier.height(6.dp))
                Text(meta.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "${meta.entries.size} 个文件 · 共 ${humanSize(meta.totalLength)} · 分片 ${humanSize(meta.pieceLength)}",
                    fontSize = 11.sp,
                    color = Color(0xFF90A4AE)
                )
                Spacer(Modifier.height(8.dp))
                Column(modifier = Modifier.heightIn(max = 200.dp)) {
                    meta.entries.take(12).forEach { entry ->
                        Text("· ${entry.path}（${humanSize(entry.length)}）", fontSize = 11.sp, color = Color(0xFFB0BEC5))
                    }
                    if (meta.entries.size > 12) {
                        Text("… 还有 ${meta.entries.size - 12} 个文件", fontSize = 11.sp, color = Color(0xFF78909C))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "web seed：${meta.webSeeds.size} 个 · tracker：${meta.trackers.size} 个",
                    fontSize = 11.sp,
                    color = Color(0xFF78909C)
                )
            }
        }
    }
}

@Composable
private fun RemoteCard(info: RemoteInfo) {
    Surface(color = Color(0xFF1E272C), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("直链", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(info.fileName, fontSize = 13.sp)
            Text(
                "${humanSize(info.totalSize)} · " + if (info.rangeSupported) "支持 Range（可多线程）" else "不支持 Range（单线程）",
                fontSize = 11.sp,
                color = Color(0xFF90A4AE)
            )
            Spacer(Modifier.height(6.dp))
            Text(info.url, fontSize = 10.sp, color = Color(0xFF607D8B))
        }
    }
}

private fun defaultSaveDir(): String {
    val downloads = File(System.getProperty("user.home"), "Downloads")
    return if (downloads.isDirectory) downloads.absolutePath else System.getProperty("user.home")
}

private fun pickDirectory(): String? {
    val chooser = JFileChooser(File(defaultSaveDir())).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = "选择下载目录"
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else {
        null
    }
}
