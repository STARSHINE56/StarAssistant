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

package com.yunx.app.data.download

import com.yunx.app.data.network.video.VideoMedia
import com.yunx.app.data.network.video.VideoMediaKind
import com.yunx.app.data.network.video.VideoParseResult
import com.yunx.app.data.network.video.VideoPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 详细命名的纯逻辑单测（不碰 Android / 网络）。
 *
 * 断言口径：时间段的期望值由同一套 `SimpleDateFormat` 现算，不在测试里硬编码日期字符串 ——
 * 否则跑在别的时区就假失败；真正的格式由 [detailNameKeepsTimeShape] 单独盯住。
 */
class MediaNamingTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun fixTimeZone() {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
        }

        private fun timePart(seconds: Long): String =
            SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(seconds * 1000L))
    }

    private fun result(
        platform: VideoPlatform = VideoPlatform.XHS,
        title: String = "",
        author: String = "",
        authorId: String = "",
        timestampSeconds: Long = 0L,
        medias: List<VideoMedia> = listOf(VideoMedia(url = "https://x/1.jpg", kind = VideoMediaKind.IMAGE))
    ) = VideoParseResult(
        platform = platform,
        title = title,
        author = author,
        authorId = authorId,
        timestampSeconds = timestampSeconds,
        medias = medias
    )

    @Test
    fun platformTagCoversAllPlatforms() {
        assertEquals("xhs", MediaNaming.platformTag(VideoPlatform.XHS))
        assertEquals("dy", MediaNaming.platformTag(VideoPlatform.DOUYIN))
        assertEquals("ks", MediaNaming.platformTag(VideoPlatform.KUAISHOU))
        assertEquals("wb", MediaNaming.platformTag(VideoPlatform.WEIBO))
        assertEquals("acfun", MediaNaming.platformTag(VideoPlatform.ACFUN))
        assertEquals("bili", MediaNaming.platformTag(VideoPlatform.BILIBILI))
        assertEquals("pixiv", MediaNaming.platformTag(VideoPlatform.PIXIV))
    }

    @Test
    fun kindTagDistinguishesMotionPhotoAndAudio() {
        assertEquals("photo", MediaNaming.kindTag(VideoMedia("u", VideoMediaKind.IMAGE)))
        assertEquals("video", MediaNaming.kindTag(VideoMedia("u", VideoMediaKind.VIDEO)))
        assertEquals("audio", MediaNaming.kindTag(VideoMedia("u", VideoMediaKind.AUDIO)))
        // 动图优先于静图：会动的那张单独标 motion
        assertEquals(
            "motion",
            MediaNaming.kindTag(VideoMedia("u", VideoMediaKind.IMAGE, motionUrl = "https://x/1.mov"))
        )
    }

    @Test
    fun detailedBuildsFullName() {
        val ts = 1_795_454_760L
        val input = result(
            title = "标题文本",
            author = "某某",
            authorId = "26545950442",
            timestampSeconds = ts,
            medias = listOf(VideoMedia("https://x/1.jpg", VideoMediaKind.IMAGE, fileName = "old_1.jpg"))
        )
        val out = MediaNaming.detailed(input)
        assertEquals(
            "xhs_某某(@26545950442)_标题文本_${timePart(ts)}_photo_1.jpg",
            out.medias[0].fileName
        )
        // 入参不被修改
        assertEquals("old_1.jpg", input.medias[0].fileName)
    }

    @Test
    fun omitsMissingAuthorIdTitleAndTime() {
        // 微博常见形态：没有标题、没有时间戳、有作者与 ID
        val out = MediaNaming.detailed(
            result(
                platform = VideoPlatform.WEIBO,
                author = "张三",
                authorId = "1234567890",
                medias = listOf(VideoMedia("https://x/v.mp4", VideoMediaKind.VIDEO, fileName = "a.mp4"))
            )
        )
        assertEquals("wb_张三(@1234567890)_video_1.mp4", out.medias[0].fileName)
    }

    @Test
    fun omitsAuthorIdSegmentWhenIdMissing() {
        val out = MediaNaming.detailed(
            result(author = "只有昵称", title = "T", medias = listOf(VideoMedia("u", VideoMediaKind.IMAGE)))
        )
        assertEquals("xhs_只有昵称_T_photo_1.jpg", out.medias[0].fileName)
        assertTrue(!out.medias[0].fileName.contains("(@)"))
    }

    @Test
    fun multiMediaSequenceIsZeroPaddedByTotalWidth() {
        val medias = (1..11).map { VideoMedia("https://x/$it.jpg", VideoMediaKind.IMAGE) }
        val out = MediaNaming.detailed(result(title = "图集", medias = medias))
        // 11 张 → 两位补零
        assertEquals("xhs_图集_photo_01.jpg", out.medias[0].fileName)
        assertEquals("xhs_图集_photo_11.jpg", out.medias[10].fileName)
    }

    @Test
    fun detailNameKeepsTimeShape() {
        val out = MediaNaming.detailed(
            result(title = "T", timestampSeconds = 1_795_454_760L, medias = listOf(VideoMedia("u", VideoMediaKind.VIDEO)))
        )
        // 时间段必须是 yyyyMMdd-HHmm 八位日期 + 连字符 + 四位时间
        assertTrue(
            "实际=${out.medias[0].fileName}",
            Regex("""^\w+_T_\d{8}-\d{4}_video_1\.mp4$""").matches(out.medias[0].fileName)
        )
    }

    @Test
    fun extensionFallsBackByKind() {
        val medias = listOf(
            VideoMedia("https://x/a", VideoMediaKind.IMAGE, fileName = "noext"),
            VideoMedia("https://x/b", VideoMediaKind.VIDEO, fileName = "clip.weird-ext"),
            VideoMedia("https://x/c", VideoMediaKind.AUDIO, fileName = "song.m4a")
        )
        val out = MediaNaming.detailed(result(title = "T", medias = medias))
        assertEquals("xhs_T_photo_1.jpg", out.medias[0].fileName)
        assertEquals("xhs_T_video_2.mp4", out.medias[1].fileName)
        assertEquals("xhs_T_audio_3.m4a", out.medias[2].fileName)
    }

    @Test
    fun sanitizesIllegalCharactersInTitleAndAuthor() {
        val out = MediaNaming.detailed(
            result(title = "a/b:c?d", author = "x|y", medias = listOf(VideoMedia("u", VideoMediaKind.IMAGE)))
        )
        assertEquals("xhs_x_y_a_b_c_d_photo_1.jpg", out.medias[0].fileName)
    }

    @Test
    fun emptyMediasReturnsSameResult() {
        val input = result(medias = emptyList())
        assertEquals(input, MediaNaming.detailed(input))
    }
}
