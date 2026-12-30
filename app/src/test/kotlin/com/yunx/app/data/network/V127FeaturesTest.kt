package com.yunx.app.data.network

import com.yunx.app.data.download.MagnetLink
import com.yunx.app.data.network.video.VideoLinkParser
import com.yunx.app.data.network.video.VideoPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2.7 新增核心能力单元测试：
 * 1. 蓝奏云泛型标题过滤与文件名回退；
 * 2. X (Twitter) & Instagram 链接识别；
 * 3. ed2k 电驴链接解析与磁力 Tracker 附加去重；
 * 4. 内置 DoH JSON 响应解析与端点路由；
 * 5. 自定义解析器与扩展网盘识别；
 * 6. PanSou 兼容网盘搜索响应解析。
 */
class V127FeaturesTest {

    @Test
    fun lanzouGenericTitleFallsBackToInf() {
        val api = LanzouApi()
        assertTrue(api.isGenericLanzouName("文件"))
        assertTrue(api.isGenericLanzouName("蓝奏云"))
        assertFalse(api.isGenericLanzouName("文件.pdf"))
        assertEquals("report.zip", api.resolveDownloadFilename("文件", "report.zip"))
        assertEquals("real.apk", api.resolveDownloadFilename("real.apk", "fallback.apk"))
        assertEquals("", api.extractTitle("<title>文件 - 蓝奏云</title>"))
        assertEquals("demo.zip", api.extractTitle("<title>demo.zip - 蓝奏云</title>"))
    }

    @Test
    fun overseasVideoLinksDetected() {
        val xLink = VideoLinkParser.parse("快看这个视频 https://x.com/elonmusk/status/1873123456789012345")
        assertNotNull(xLink)
        assertEquals(VideoPlatform.X, xLink!!.platform)
        assertEquals("1873123456789012345", xLink.id)

        val igLink = VideoLinkParser.parse("https://www.instagram.com/reel/CxYz123AbCd/?igsh=abc")
        assertNotNull(igLink)
        assertEquals(VideoPlatform.INSTAGRAM, igLink!!.platform)
        assertEquals("CxYz123AbCd", igLink.id)
    }

    @Test
    fun ed2kAndMagnetTrackerEnrichment() {
        val ed2k = "ed2k://|file|Ubuntu%2024.04.iso|5242880000|ABCDEF1234567890ABCDEF1234567890|/"
        assertTrue(MagnetLink.isEd2k(ed2k))
        assertTrue(MagnetLink.isP2pLink(ed2k))
        assertEquals("Ubuntu 24.04.iso", MagnetLink.ed2kDisplayName(ed2k))
        assertEquals(5242880000L, MagnetLink.ed2kSize(ed2k))

        val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&tr=udp%3A%2F%2Fa.test%3A80"
        val enriched = MagnetLink.appendTrackers(
            magnet,
            listOf("udp://a.test:80", "udp://b.test:1337/announce", "invalid-tracker")
        )
        assertTrue(enriched.contains("b.test"))
        assertFalse(enriched.contains("invalid-tracker"))
        assertEquals(2, MagnetLink.parse(enriched)?.trackers?.size)
    }

    @Test
    fun dohJsonResponseParsing() {
        val json = """
            {
              "Status": 0,
              "Answer": [
                {"name": "example.com.", "type": 1, "TTL": 120, "data": "93.184.216.34"}
              ]
            }
        """.trimIndent()
        val parsed = DohDns.parseDohJsonResponse(json)
        assertNotNull(parsed)
        assertEquals("93.184.216.34", parsed!!.first.first().hostAddress)
        assertEquals(120L, parsed.second)
        assertNull(DohDns.resolveEndpoint(DohDns.MODE_OFF, null))
        assertEquals(DohDns.URL_ALIDNS, DohDns.resolveEndpoint(DohDns.MODE_ALIDNS, null))
    }

    @Test
    fun customParserMatchesExtendedDrivesAndRules() {
        val m1 = CustomParserEngine.match("分享给你 https://cloud.189.cn/t/AbCd1234 提取码：8899")
        assertNotNull(m1)
        assertEquals("天翼云盘", m1!!.driveName)
        assertEquals("8899", m1.passcode)

        val rulesJson = CustomParserEngine.encodeRules(
            listOf(
                CustomParserEngine.CustomRule(
                    id = "r1",
                    name = "测试盘",
                    urlPattern = "demo\\.pan\\.test/s/",
                    apiTemplate = "https://api.test/parse?url={url}"
                )
            )
        )
        val parsedRules = CustomParserEngine.parseRules(rulesJson)
        val m2 = CustomParserEngine.match("https://demo.pan.test/s/xyz", parsedRules)
        assertNotNull(m2)
        assertEquals("测试盘", m2!!.driveName)
        assertNotNull(m2.matchedRule)
    }

    @Test
    fun panSearchClientParsesPanSouResponse() {
        val json = """
            {
              "code": 0,
              "data": {
                "merged_by_type": {
                  "quark": [
                    {
                      "note": "星辰测试合集",
                      "url": "https://pan.quark.cn/s/abcdef123456",
                      "password": "qwer",
                      "datetime": "2026-12-30"
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val items = PanSearchClient.parseResponse(json)
        assertEquals(1, items.size)
        assertEquals("星辰测试合集", items[0].title)
        assertEquals("quark", items[0].cloudType)
        assertTrue(items[0].toResolvableText().contains("提取码：qwer"))
    }
}
