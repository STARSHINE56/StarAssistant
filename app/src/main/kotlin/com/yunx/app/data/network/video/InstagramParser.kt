package com.yunx.app.data.network.video

import com.yunx.app.data.network.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Instagram 帖子 / Reels 视频与图片解析器。
 *
 * 优先解析公开 embed 页面中的视频直链与高清图链接；可选携带 Cookie 提升受限内容的成功率。
 */
object InstagramParser : VideoParser {

    override val platform: VideoPlatform = VideoPlatform.INSTAGRAM

    private val SHORTCODE_REGEX = Regex(
        """instagram\.com/(?:p|reel|reels|tv)/([A-Za-z0-9_\-]+)""",
        RegexOption.IGNORE_CASE
    )
    private val VIDEO_URL_REGEX = Regex("""\"video_url\"\s*:\s*\"(https?:\\?/\\?/[^"]+)\"""")
    private val DISPLAY_URL_REGEX = Regex("""\"display_url\"\s*:\s*\"(https?:\\?/\\?/[^"]+)\"""")
    private val OG_VIDEO_REGEX = Regex("""<meta\s+property=["']og:video["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val OG_IMAGE_REGEX = Regex("""<meta\s+property=["']og:image["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val OG_TITLE_REGEX = Regex("""<meta\s+property=["']og:title["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    override suspend fun parse(link: DetectedVideoLink, cookie: String): VideoParseResult =
        withContext(Dispatchers.IO) {
            val shortcode = SHORTCODE_REGEX.find(link.url)?.groupValues?.getOrNull(1)
                ?: link.id.takeIf { it.isNotBlank() }
                ?: throw VideoParseException(VideoParseErrorKind.UNSUPPORTED, "无法识别 Instagram 作品短码")

            val embedUrl = "https://www.instagram.com/p/$shortcode/embed/captioned/"
            val headers = buildMap {
                put("User-Agent", VideoHttp.UA_CHROME)
                put("Accept-Language", "en-US,en;q=0.9")
                if (cookie.isNotBlank()) put("Cookie", cookie)
            }
            val reqBuilder = Request.Builder().url(embedUrl)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }

            val html = runCatching {
                HttpClients.apiClient().newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 404) {
                        throw VideoParseException(VideoParseErrorKind.NOT_FOUND, "Instagram 作品不存在或已被删除")
                    }
                    resp.body?.string().orEmpty()
                }
            }.getOrElse { e ->
                if (e is VideoParseException) throw e
                throw VideoParseException(VideoParseErrorKind.NETWORK, "请求 Instagram 失败：${e.message}", e)
            }

            val medias = mutableListOf<VideoMedia>()
            val seen = LinkedHashSet<String>()
            val dlHeaders = mapOf(
                "User-Agent" to VideoHttp.UA_CHROME,
                "Referer" to "https://www.instagram.com/"
            )

            VIDEO_URL_REGEX.findAll(html).forEach { m ->
                val u = unescapeJsonUrl(m.groupValues[1])
                if (u.startsWith("http") && seen.add(u)) {
                    medias.add(
                        VideoMedia(
                            url = u,
                            kind = VideoMediaKind.VIDEO,
                            fileName = "ig_${shortcode}_${medias.size + 1}.mp4",
                            quality = "MP4",
                            headers = dlHeaders
                        )
                    )
                }
            }
            if (medias.isEmpty()) {
                OG_VIDEO_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { raw ->
                    val u = unescapeHtml(raw)
                    if (u.startsWith("http") && seen.add(u)) {
                        medias.add(
                            VideoMedia(
                                url = u,
                                kind = VideoMediaKind.VIDEO,
                                fileName = "ig_${shortcode}.mp4",
                                quality = "MP4",
                                headers = dlHeaders
                            )
                        )
                    }
                }
            }
            DISPLAY_URL_REGEX.findAll(html).forEach { m ->
                val u = unescapeJsonUrl(m.groupValues[1])
                if (u.startsWith("http") && seen.add(u)) {
                    medias.add(
                        VideoMedia(
                            url = u,
                            kind = VideoMediaKind.IMAGE,
                            fileName = "ig_${shortcode}_${medias.size + 1}.jpg",
                            quality = "原图",
                            headers = dlHeaders
                        )
                    )
                }
            }
            if (medias.isEmpty()) {
                OG_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { raw ->
                    val u = unescapeHtml(raw)
                    if (u.startsWith("http") && seen.add(u)) {
                        medias.add(
                            VideoMedia(
                                url = u,
                                kind = VideoMediaKind.IMAGE,
                                fileName = "ig_${shortcode}.jpg",
                                quality = "原图",
                                headers = dlHeaders
                            )
                        )
                    }
                }
            }

            if (medias.isEmpty()) {
                throw VideoParseException(
                    VideoParseErrorKind.BLOCKED,
                    "未能从 Instagram 页面提取媒体，可能需要配置网络代理或在账号页导入 Cookie"
                )
            }

            val title = OG_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?.let(::unescapeHtml)?.trim().orEmpty()
                .ifBlank { "Instagram $shortcode" }

            VideoParseResult(
                platform = VideoPlatform.INSTAGRAM,
                title = title,
                cover = medias.firstOrNull { it.kind == VideoMediaKind.IMAGE }?.url.orEmpty(),
                url = link.url,
                medias = medias
            )
        }

    private fun unescapeJsonUrl(raw: String): String =
        raw.replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")

    private fun unescapeHtml(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&#x2F;", "/")
}
