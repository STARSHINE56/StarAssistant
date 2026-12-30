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

package com.yunx.app.ui.resolve

import com.yunx.app.ui.MobileDataDialogHost

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xingchen.assistant.R
import com.yunx.app.data.download.MagnetLink
import com.yunx.app.data.network.C139KoulingParser
import com.yunx.app.data.network.GitHubLinkParser
import com.yunx.app.data.network.ShareLinkParser
import com.yunx.app.data.network.SharePlatform
import com.yunx.app.data.network.XunleiKouling
import com.yunx.app.data.network.model.ShareFile
import com.yunx.app.data.network.video.VideoLinkParser
import com.yunx.app.data.network.video.VideoMedia
import com.yunx.app.data.prefs.SettingsRepository
import com.yunx.app.ui.items.logoRes
import com.yunx.app.ui.theme.ComposeEmptyActivityTheme
import com.yunx.app.ui.viewmodel.ResolveUiState
import com.yunx.app.ui.viewmodel.ResolveViewModel
import kotlinx.coroutines.delay

/**
 * 控制中心快捷磁贴唤起的轻量解析悬浮窗。
 *
 * 全程运行在独立的透明悬浮窗口中，不进入主界面；
 * 支持剪贴板识别卡片、一键解析、文件详情查看，并在触发下载后直接在后台启动下载并优雅关闭退出。
 */
class FloatResolveActivity : ComponentActivity() {

    // 窗口获焦与前台触发器：通知栏收起完毕、窗口真正取得焦点后触发剪贴板检测
    private val focusTrigger = mutableStateOf(0)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            focusTrigger.value++
        }
    }

    override fun onResume() {
        super.onResume()
        focusTrigger.value++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 先切到悬浮窗专用主题（透明背景 + 无标题），再 super.onCreate
        setTheme(R.style.Theme_FloatingDialog)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            ComposeEmptyActivityTheme {
                val viewModel: ResolveViewModel = viewModel(
                    factory = ResolveViewModel.Factory.createDefault(this)
                )

                // 监听下载入队事件：入队后弹轻提示并直接关闭退出悬浮窗
                LaunchedEffect(viewModel.downloadStarted) {
                    if (viewModel.downloadStarted) {
                        viewModel.consumeDownloadStarted()
                        Toast.makeText(
                            this@FloatResolveActivity,
                            "已加入下载队列",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    }
                }

                FloatResolveScreen(
                    viewModel = viewModel,
                    focusTrigger = focusTrigger.value,
                    onClose = { finish() }
                )
            }
        }
    }
}

@Composable
fun FloatResolveScreen(
    viewModel: ResolveViewModel,
    focusTrigger: Int,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val uiState = viewModel.uiState

    var link by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }
    var clipboardSuggestion by remember { mutableStateOf<String?>(null) }
    var ignoredClipboard by remember { mutableStateOf<String?>(null) }

    // 剪贴板检测核心函数：前台有焦点时读取
    val detectClipboard: () -> Unit = {
        val enabled = SettingsRepository(context).clipboardSuggestEnabled
        if (enabled && uiState is ResolveUiState.Idle) {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (!text.isNullOrBlank() && text != link && text != ignoredClipboard) {
                    if (ShareLinkParser.parse(text) != null ||
                        GitHubLinkParser.parse(text) != null ||
                        VideoLinkParser.looksLikeVideoLink(text) ||
                        C139KoulingParser.parse(text) != null ||
                        XunleiKouling.looksLikeKouling(text) ||
                        MagnetLink.isMagnet(text)
                    ) {
                        clipboardSuggestion = text
                    }
                }
            }
        }
    }

    // 窗口获焦触发 + 延迟重试（应对 Android 10+ 控制中心收起动效延迟，确保获得 Window Focus 后能读到）
    LaunchedEffect(focusTrigger) {
        detectClipboard()
        delay(200)
        detectClipboard()
        delay(500)
        detectClipboard()
    }

    // 监听剪贴板变更：悬浮窗打开期间用户复制新链接也能立刻识别
    // （Activity 的 onResume/onWindowFocusChanged 已经通过 focusTrigger 触发首轮检测，
    //   这里只补「窗口已在前台、用户又复制了一次」这一种情况）
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            detectClipboard()
        }
        cm?.addPrimaryClipChangedListener(clipListener)
        onDispose {
            cm?.removePrimaryClipChangedListener(clipListener)
        }
    }

    // 监听获取下载直链成功的事件并直接开始下载
    LaunchedEffect(viewModel.downloadLink) {
        val linkObj = viewModel.downloadLink
        if (linkObj != null) {
            viewModel.dismissDownloadDialog()
            viewModel.startDownload(linkObj)
        }
    }

    // 最外层暗化全屏蒙层：点击外部空白直接退出
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            ),
        contentAlignment = Alignment.Center
    ) {
        // 中间浮动圆角卡片：阻断点击事件穿透到遮罩
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 580.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                when (val state = uiState) {
                    is ResolveUiState.Idle, is ResolveUiState.Error -> {
                        FloatInputContent(
                            link = link,
                            pwd = pwd,
                            onLinkChange = { link = it },
                            onPwdChange = { pwd = it },
                            onStartResolve = {
                                if (link.isNotBlank()) {
                                    viewModel.startVideoResolve(link.trim(), pwd.trim().takeIf { it.isNotEmpty() })
                                }
                            },
                            errorMessage = (state as? ResolveUiState.Error)?.message,
                            clipboardSuggestion = clipboardSuggestion,
                            onPasteSuggestion = { suggestion, parsedPwd ->
                                link = suggestion
                                if (!parsedPwd.isNullOrBlank()) pwd = parsedPwd
                                clipboardSuggestion = null
                                viewModel.startVideoResolve(suggestion, parsedPwd)
                            },
                            onDismissSuggestion = {
                                ignoredClipboard = clipboardSuggestion
                                clipboardSuggestion = null
                            },
                            onClose = onClose
                        )
                    }

                    is ResolveUiState.Loading -> {
                        FloatLoadingContent(
                            onCancel = { viewModel.backToInput() }
                        )
                    }

                    is ResolveUiState.Detail -> {
                        FloatDetailContent(
                            sessionTitle = state.session.title.ifBlank { "分享内容" },
                            files = state.files,
                            onFileDownload = { file ->
                                if (file.isdir) {
                                    viewModel.openFolder(file)
                                } else {
                                    viewModel.fetchDownloadLink(file)
                                }
                            },
                            onBack = {
                                viewModel.goBack()
                            }
                        )
                    }

                    is ResolveUiState.Video -> {
                        FloatVideoContent(
                            title = state.result.title,
                            medias = state.result.medias,
                            onDownloadMedia = { media ->
                                viewModel.downloadVideoMedia(media)
                            },
                            onBack = { viewModel.backToInput() }
                        )
                    }
                }
            }
        }
    }
}

/**
 * 解析输入界面（附带悬浮剪贴板建议卡片）
 */
@Composable
private fun FloatInputContent(
    link: String,
    pwd: String,
    onLinkChange: (String) -> Unit,
    onPwdChange: (String) -> Unit,
    onStartResolve: () -> Unit,
    errorMessage: String?,
    clipboardSuggestion: String?,
    onPasteSuggestion: (text: String, pwd: String?) -> Unit,
    onDismissSuggestion: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶栏：标题与关闭按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "快速解析",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "粘贴分享链接，自动识别平台",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 剪贴板检测到的分享链接提示卡片
        AnimatedVisibility(
            visible = clipboardSuggestion != null,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically()
        ) {
            clipboardSuggestion?.let { suggestion ->
                val shareParsed = ShareLinkParser.parse(suggestion)
                val c139Parsed = C139KoulingParser.parse(suggestion)
                val githubParsed = GitHubLinkParser.parse(suggestion)
                val videoParsed = VideoLinkParser.parse(suggestion)
                val isXunlei = XunleiKouling.looksLikeKouling(suggestion)

                val platformName = when {
                    videoParsed != null -> videoParsed.platform.displayName
                    githubParsed != null -> "GitHub"
                    shareParsed != null -> shareParsed.platform.displayName
                    c139Parsed != null -> SharePlatform.C139.displayName
                    isXunlei -> SharePlatform.XUNLEI.displayName
                    MagnetLink.isMagnet(suggestion) -> "磁力链接"
                    else -> "分享链接"
                }
                val platformLogo = when {
                    videoParsed != null -> videoParsed.platform.logoRes()
                    githubParsed != null -> SharePlatform.GITHUB.logoRes()
                    shareParsed != null -> shareParsed.platform.logoRes()
                    c139Parsed != null -> SharePlatform.C139.logoRes()
                    isXunlei -> SharePlatform.XUNLEI.logoRes()
                    else -> null
                }
                val parsedPwd = shareParsed?.pwd ?: c139Parsed?.password

                FloatClipboardSuggestCard(
                    platformName = platformName,
                    platformLogo = platformLogo,
                    onPaste = { onPasteSuggestion(suggestion, parsedPwd) },
                    onDismiss = onDismissSuggestion
                )
            }
        }

        // 链接输入框
        OutlinedTextField(
            value = link,
            onValueChange = onLinkChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = "粘贴分享链接 / 磁力链接 / 迅雷口令……",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            minLines = 3,
            maxLines = 5,
            shape = MaterialTheme.shapes.large
        )

        // 提取码输入框
        OutlinedTextField(
            value = pwd,
            onValueChange = onPwdChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("提取码（可选）") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            singleLine = true,
            shape = MaterialTheme.shapes.large
        )

        // 错误提示
        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // 开始解析大按钮
        Button(
            onClick = onStartResolve,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            enabled = link.isNotBlank(),
            shape = MaterialTheme.shapes.large
        ) {
            Text(
                text = "开始解析",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * 剪贴板建议卡片
 */
@Composable
private fun FloatClipboardSuggestCard(
    platformName: String,
    @DrawableRes platformLogo: Int?,
    onPaste: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (platformLogo != null) {
                    Image(
                        painter = painterResource(platformLogo),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "检测到 $platformName 分享链接",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "从剪贴板粘贴并解析？",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "忽略",
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onPaste) {
                    Text("粘贴并解析")
                }
            }
        }
    }
}

/**
 * 解析加载中
 */
@Composable
private fun FloatLoadingContent(
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "正在获取文件列表…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(20.dp))
        TextButton(onClick = onCancel) {
            Text("取消")
        }
    }
}

/**
 * 解析结果文件列表展示
 */
@Composable
private fun FloatDetailContent(
    sessionTitle: String,
    files: List<ShareFile>,
    onFileDownload: (ShareFile) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回"
                )
            }
            Text(
                text = sessionTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "这个文件夹是空的",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                items(files) { file ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onFileDownload(file) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (file.isdir) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                            contentDescription = null,
                            tint = if (file.isdir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.fname,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!file.isdir) {
                                Text(
                                    text = formatFileSize(context, file.fsize),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (!file.isdir) {
                            IconButton(onClick = { onFileDownload(file) }) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = "开始下载",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 视频解析结果展示
 */
@Composable
private fun FloatVideoContent(
    title: String,
    medias: List<VideoMedia>,
    onDownloadMedia: (VideoMedia) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回"
                )
            }
            Text(
                text = title.ifBlank { "在线预览" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
        ) {
            items(medias) { media ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDownloadMedia(media) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.InsertDriveFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.fileName.ifBlank { media.url.substringAfterLast('/') },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (media.size > 0) {
                            Text(
                                text = formatFileSize(context, media.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { onDownloadMedia(media) }) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "开始下载",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

private fun formatFileSize(context: Context, bytes: Long): String =
    if (bytes <= 0) "--" else Formatter.formatFileSize(context, bytes)
