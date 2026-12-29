package com.yunx.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private val DesktopColorScheme = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF64D2FF),
    background = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFF2C2C2E),
    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFFAEAEB2),
    outline = Color(0xFF48484A),
    outlineVariant = Color(0xFF38383A),
    error = Color(0xFFFF453A)
)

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
    val state = rememberWindowState(width = 960.dp, height = 700.dp)
    Window(onCloseRequest = ::exitApplication, state = state, title = "星辰助手 · 桌面版") {
        MaterialTheme(colorScheme = DesktopColorScheme) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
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
    var status by remember { mutableStateOf("粘贴直链或磁力链接，点击「识别」开始探测") }
    val logs = remember { mutableStateListOf<String>() }

    fun log(text: String) {
        logs.add(text)
        if (logs.size > 200) logs.removeAt(0)
        status = text
    }

    fun detect() {
        val raw = link.trim()
        if (raw.isEmpty()) {
            status = "请先粘贴链接"
            return
        }
        magnet = null
        remote = null
        if (MagnetLink.isMagnet(raw)) {
            val hash = MagnetLink.infoHash(raw)
            log("识别到磁力链接，info hash = ${hash.ifEmpty { "（解析失败）" }}")
            scope.launch {
                status = "正在向缓存站点获取种子元数据（最多 6 秒）…"
                val meta = withContext(Dispatchers.IO) { MagnetMetaResolver.resolveMagnet(raw) }
                magnet = MagnetPreview(hash, meta)
                status = if (meta == null) {
                    "未取到种子元数据：磁力链接仍有效，桌面版暂未内置 BT 引擎"
                } else {
                    "已获取种子：${meta.name}（${meta.entries.size} 个文件，共 ${humanSize(meta.totalLength)}）"
                }
            }
        } else if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            scope.launch {
                status = "正在探测远端文件信息…"
                val result = runCatching { withContext(Dispatchers.IO) { downloader.probe(raw) } }
                result.onSuccess {
                    remote = it
                    status = "可下载：${it.fileName}（${humanSize(it.totalSize)}，" +
                        if (it.rangeSupported) "支持多线程分片" else "仅支持单线程" + "）"
                }.onFailure { log("探测失败：${it.message}") }
            }
        } else {
            status = "暂仅支持 http(s) 直链与磁力链接；网盘分享解析将在后续桌面版本接入"
        }
    }

    fun start() {
        val info = remote
        if (info == null) {
            status = "请先识别一个可下载的直链"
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶部标题区
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "星辰助手",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "直链多线程下载 · 磁力种子元数据预览",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = "Desktop v1.2.6",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // 输入与操作卡片
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; magnet = null; remote = null },
                    label = { Text("直链 / 磁力链接") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { detect() },
                        enabled = !running,
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("识别") }

                    FilledTonalButton(
                        onClick = { start() },
                        enabled = !running && remote != null,
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("开始下载") }

                    if (running) {
                        TextButton(
                            onClick = { cancelFlag = true; status = "正在停止…" },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("停止") }
                    }

                    Spacer(Modifier.weight(1f))

                    Text("并发线程", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = threads.toString(),
                        onValueChange = { text -> text.toIntOrNull()?.let { threads = it.coerceIn(1, 64) } },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.width(80.dp)
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("保存位置", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = saveDir,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { pickDirectory()?.let { saveDir = it } }) { Text("选择目录") }
                    TextButton(onClick = { saveDir = defaultSaveDir() }) { Text("默认") }
                }
            }
        }

        // 传输进度卡片
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProgressBar(progress)
                val p = progress
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (p == null) "等待任务" else "${humanSize(p.downloaded)} / ${humanSize(p.total)}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (p == null) "—" else "${humanSpeed(p.bytesPerSec)} · 剩余 ${humanRemain(p.remainSeconds)}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 详情与日志滚动区
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            magnet?.let { MagnetCard(it) }
            remote?.let { RemoteCard(it) }
            if (logs.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("运行日志", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        logs.asReversed().forEach { line ->
                            Text("· $line", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // 底部状态栏
        Text(
            text = status,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ProgressBar(progress: TransferProgress?) {
    val fraction = progress?.fraction ?: 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

@Composable
private fun MagnetCard(preview: MagnetPreview) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("磁力种子预览", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "info hash：${preview.infoHash.ifEmpty { "无法解析" }}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val meta = preview.meta
            if (meta == null) {
                Text(
                    "未取到种子元数据。桌面版暂未内置 BT 引擎，磁力下载将在后续版本接入。",
                    fontSize = 12.sp,
                    color = Color(0xFFFF9F0A)
                )
            } else {
                Text(meta.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    "${meta.entries.size} 个文件 · 共 ${humanSize(meta.totalLength)} · 分片 ${humanSize(meta.pieceLength)}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(modifier = Modifier.heightIn(max = 200.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    meta.entries.take(12).forEach { entry ->
                        Text("· ${entry.path}（${humanSize(entry.length)}）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                    if (meta.entries.size > 12) {
                        Text("… 还有 ${meta.entries.size - 12} 个文件", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "web seed：${meta.webSeeds.size} 个 · tracker：${meta.trackers.size} 个",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RemoteCard(info: RemoteInfo) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("直链文件信息", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(info.fileName, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                "${humanSize(info.totalSize)} · " + if (info.rangeSupported) "支持 Range 多线程" else "不支持 Range（单线程）",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(info.url, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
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
