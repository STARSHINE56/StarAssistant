package com.yunx.app.data.network.video

import com.yunx.app.data.network.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * X (Twitter) 视频与图片解析器。
 *
 * 通过 FxTwitter / VxTwitter 公共状态接口解析推文中的视频与高清原图，免登录即可使用。
 */
object XTwitterParser : VideoParser {

    override val platform: VideoPlatform = VideoPlatform.X

    private val STATUS_REGEX = Regex(
        """(?:twitter\.com|x\.com|fxtwitter\.com|vxtwitter\.com)/(?:i/web|([^/?#\s]+))/status/(\d+)""",
        RegexOption.IGNORE_CASE
    )

    override suspend fun parse(link: DetectedVideoLink, cookie: String): VideoParseResult =
        withContext(Dispatchers.IO) {
            val match = STATUS_REGEX.find(link.url)
            val user = match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "i"
            val tweetId = match?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() }
                ?: link.id.takeIf { it.isNotBlank() }
                ?: throw VideoParseException(VideoParseErrorKind.UNSUPPORTED, "无法识别 X / Twitter 推文 ID")

            val fxResult = runCatching { fetchFromFxTwitter(user, tweetId, link.url) }.getOrNull()
            if (fxResult != null && fxResult.medias.isNotEmpty()) return@withContext fxResult

            val vxResult = runCatching { fetchFromVxTwitter(user, tweetId, link.url) }.getOrNull()
            if (vxResult != null && vxResult.medias.isNotEmpty()) return@withContext vxResult

            throw VideoParseException(
                VideoParseErrorKind.NOT_FOUND,
                "未在推文中找到可下载的视频或图片，请检查网络代理或链接有效性"
            )
        }

    private fun fetchFromFxTwitter(user: String, tweetId: String, originalUrl: String): VideoParseResult? {
        val apiUrl = "https://api.fxtwitter.com/$user/status/$tweetId"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", VideoHttp.UA_CHROME)
            .header("Accept", "application/json")
            .build()
        val body = HttpClients.apiClient().newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        val tweet = root.optJSONObject("tweet") ?: return null
        val text = tweet.optString("text", "").trim()
        val authorObj = tweet.optJSONObject("author")
        val authorName = authorObj?.optString("name", "").orEmpty()
        val authorId = authorObj?.optString("screen_name", "").orEmpty()
        val avatar = authorObj?.optString("avatar_url", "").orEmpty()
        val createdAt = tweet.optLong("created_timestamp", 0L)
        val mediaObj = tweet.optJSONObject("media") ?: return null

        val medias = mutableListOf<VideoMedia>()
        val videos = mediaObj.optJSONArray("videos")
        if (videos != null) {
            for (i in 0 until videos.length()) {
                val v = videos.optJSONObject(i) ?: continue
                val url = v.optString("url", "").trim()
                if (url.isBlank()) continue
                val w = v.optInt("width", 0)
                val h = v.optInt("height", 0)
                val quality = if (w > 0 && h > 0) "${w}x${h}" else "MP4"
                medias.add(
                    VideoMedia(
                        url = url,
                        kind = VideoMediaKind.VIDEO,
                        fileName = "x_${tweetId}_${i + 1}.mp4",
                        quality = quality,
                        headers = mapOf("User-Agent" to VideoHttp.UA_CHROME)
                    )
                )
            }
        }
        val photos = mediaObj.optJSONArray("photos")
        if (photos != null) {
            for (i in 0 until photos.length()) {
                val p = photos.optJSONObject(i) ?: continue
                val url = p.optString("url", "").trim()
                if (url.isBlank()) continue
                medias.add(
                    VideoMedia(
                        url = url,
                        kind = VideoMediaKind.IMAGE,
                        fileName = "x_${tweetId}_${i + 1}.jpg",
                        quality = "原图",
                        headers = mapOf("User-Agent" to VideoHttp.UA_CHROME)
                    )
                )
            }
        }
        val cover = mediaObj.optJSONArray("videos")?.optJSONObject(0)?.optString("thumbnail_url", "")
            ?.takeIf { it.isNotBlank() }
            ?: photos?.optJSONObject(0)?.optString("url", "").orEmpty()

        return VideoParseResult(
            platform = VideoPlatform.X,
            title = text.lineSequence().firstOrNull()?.take(80)?.ifBlank { "X 推文 $tweetId" } ?: "X 推文 $tweetId",
            author = authorName.ifBlank { authorId },
            authorId = authorId,
            avatar = avatar,
            cover = cover,
            text = text,
            timestampSeconds = createdAt,
            url = originalUrl,
            medias = medias
        )
    }

    private fun fetchFromVxTwitter(user: String, tweetId: String, originalUrl: String): VideoParseResult? {
        val apiUrl = "https://api.vxtwitter.com/$user/status/$tweetId"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", VideoHttp.UA_CHROME)
            .header("Accept", "application/json")
            .build()
        val body = HttpClients.apiClient().newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        val text = root.optString("text", "").trim()
        val authorName = root.optString("user_name", "")
        val authorId = root.optString("user_screen_name", "")
        val avatar = root.optString("user_profile_image_url", "")
        val createdAt = root.optLong("date_epoch", 0L)
        val mediaExtended = root.optJSONArray("media_extended") ?: return null

        val medias = mutableListOf<VideoMedia>()
        var cover = ""
        for (i in 0 until mediaExtended.length()) {
            val item = mediaExtended.optJSONObject(i) ?: continue
            val url = item.optString("url", "").trim()
            if (url.isBlank()) continue
            val type = item.optString("type", "").lowercase()
            if (cover.isBlank()) {
                cover = item.optString("thumbnail_url", "").ifBlank { url }
            }
            if (type == "video" || type == "gif") {
                medias.add(
                    VideoMedia(
                        url = url,
                        kind = VideoMediaKind.VIDEO,
                        fileName = "x_${tweetId}_${i + 1}.mp4",
                        quality = if (type == "gif") "GIF" else "MP4",
                        headers = mapOf("User-Agent" to VideoHttp.UA_CHROME)
                    )
                )
            } else {
                medias.add(
                    VideoMedia(
                        url = url,
                        kind = VideoMediaKind.IMAGE,
                        fileName = "x_${tweetId}_${i + 1}.jpg",
                        quality = "原图",
                        headers = mapOf("User-Agent" to VideoHttp.UA_CHROME)
                    )
                )
            }
        }
        return VideoParseResult(
            platform = VideoPlatform.X,
            title = text.lineSequence().firstOrNull()?.take(80)?.ifBlank { "X 推文 $tweetId" } ?: "X 推文 $tweetId",
            author = authorName.ifBlank { authorId },
            authorId = authorId,
            avatar = avatar,
            cover = cover,
            text = text,
            timestampSeconds = createdAt,
            url = originalUrl,
            medias = medias
        )
    }
}
