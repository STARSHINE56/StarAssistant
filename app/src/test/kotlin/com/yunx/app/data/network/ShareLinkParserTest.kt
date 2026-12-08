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

package com.yunx.app.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkParserTest {

    @Test
    fun parsesAllSupportedPlatforms() {
        val cases = listOf(
            "https://pan.quark.cn/s/Abc123?pwd=a1B2" to (SharePlatform.QUARK to "Abc123"),
            "https://drive.uc.cn/s/Abc123" to (SharePlatform.UC to "Abc123"),
            "https://pan.xunlei.com/s/Abc_123-xy" to (SharePlatform.XUNLEI to "Abc_123-xy"),
            "https://pan.baidu.com/s/1Abc_123-xy?pwd=9xYz" to (SharePlatform.BAIDU to "Abc_123-xy"),
            "https://yun.139.com/shareweb/#/w/i/Abc_123" to (SharePlatform.C139 to "Abc_123"),
            "https://www.123pan.com/s/2785Vv-T4Ded" to (SharePlatform.PAN123 to "2785Vv-T4Ded"),
            "https://115.com/s/swz54f736y2?password=y118" to (SharePlatform.PAN115 to "swz54f736y2")
        )

        cases.forEach { (text, expected) ->
            val parsed = ShareLinkParser.parse(text)!!
            assertEquals(expected.first, parsed.platform)
            assertEquals(expected.second, parsed.shareId)
        }
    }

    @Test
    fun explicitTextPasswordIsExtracted() {
        val parsed = ShareLinkParser.parse("链接 https://drive.uc.cn/s/Abc123 提取码：a1B2")!!
        assertEquals("a1B2", parsed.pwd)
    }

    @Test
    fun parsesPan115Forms() {
        // 链接 ?password= 直接带码
        val withQuery = ShareLinkParser.parse("https://115cdn.com/s/swz54f736y2?password=y118")!!
        assertEquals(SharePlatform.PAN115, withQuery.platform)
        assertEquals("swz54f736y2", withQuery.shareId)
        assertEquals("y118", withQuery.pwd)
        // 口令形式：/<share_code>-<code>/
        val command = ShareLinkParser.parse("https://115.com/swz54f736y2-y118/")!!
        assertEquals(SharePlatform.PAN115, command.platform)
        assertEquals("swz54f736y2", command.shareId)
        assertEquals("y118", command.pwd)
    }

    @Test
    fun rejectsUnrelatedUrl() {
        assertNull(ShareLinkParser.parse("https://example.com/s/Abc123"))
    }

    @Test
    fun parsesGuangyaAndLanzouWithoutMisjudgingILanzou() {
        // 光鸭：https://www.guangyapan.com/s/{shareId}
        val guangya = ShareLinkParser.parse("https://www.guangyapan.com/s/Share123")!!
        assertEquals(SharePlatform.GUANGYA, guangya.platform)
        assertEquals("Share123", guangya.shareId)

        // 蓝奏云域名族 lanzou 系列 / lan[zs]o[ux]：子域、文件分享(i...)、文件夹分享(b...)与提取码
        val lanzouSub = ShareLinkParser.parse("https://wwx.lanzoui.com/iAbc123")!!
        assertEquals(SharePlatform.LANZOU, lanzouSub.platform)
        assertEquals("iAbc123", lanzouSub.shareId)
        val lanzouFolder = ShareLinkParser.parse("https://pan.lanzou.com/bFolder1?pwd=a1B2")!!
        assertEquals(SharePlatform.LANZOU, lanzouFolder.platform)
        assertEquals("bFolder1", lanzouFolder.shareId)
        assertEquals("a1B2", lanzouFolder.pwd)

        // 蓝奏云优享版：识别为 ILANZOU（不再误判为蓝奏云），分享路径 /s/<id>
        val ilanzou = ShareLinkParser.parse("https://www.ilanzou.com/s/Abc123")!!
        assertEquals(SharePlatform.ILANZOU, ilanzou.platform)
        assertEquals("Abc123", ilanzou.shareId)
        val ilanzouBare = ShareLinkParser.parse("https://ilanzou.com/s/Abc123")!!
        assertEquals(SharePlatform.ILANZOU, ilanzouBare.platform)
    }

    @Test
    fun parsesLanznHostFamily() {
        // 新域名族 lanzn（issue #197）：https://<用户子域>.lanzn.com/<shareId>
        val file = ShareLinkParser.parse("https://wow2333.lanzn.com/iXnuF4c8sqmb")!!
        assertEquals(SharePlatform.LANZOU, file.platform)
        assertEquals("iXnuF4c8sqmb", file.shareId)

        val folder = ShareLinkParser.parse("https://aaa.lanzn.com/b0abcd?pwd=1234")!!
        assertEquals(SharePlatform.LANZOU, folder.platform)
        assertEquals("b0abcd", folder.shareId)
        assertEquals("1234", folder.pwd)

        // 域名族改动必须同步到 LanzouConstants：否则会出现「抠得出 shareId、却判不是蓝奏云」
        assertTrue(LanzouConstants.isLanzouHost("wow2333.lanzn.com"))
        assertTrue(LanzouConstants.isLanzouHost("lanzn.com"))
        // 回归：老族与优享版都不能被新规则带跑偏
        assertTrue(LanzouConstants.isLanzouHost("wwx.lanzoui.com"))
        assertFalse(LanzouConstants.isLanzouHost("www.ilanzou.com"))
    }

    @Test
    fun parsesNewShareDomainsAndForms() {
        // 123 镜像域名 / 无 www / share 子域 / srr 接口，ShareKey 形态保持不变
        listOf(
            "https://www.123684.com/s/abcd-efgh" to "abcd-efgh",
            "https://www.123912.com/s/zz-99" to "zz-99",
            "https://www.123pan.cn/s/qq-ww" to "qq-ww",
            "https://123.share.123pan.cn/123pan/aa-bb" to "aa-bb",
            "https://www.123pan.cn/api/srr?sk=aa-bb&st=s" to "aa-bb"
        ).forEach { (text, id) ->
            val parsed = ShareLinkParser.parse(text)!!
            assertEquals(SharePlatform.PAN123, parsed.platform)
            assertEquals(id, parsed.shareId)
        }

        // UC 短链域名 fast.uc.cn
        assertEquals(SharePlatform.UC, ShareLinkParser.parse("https://fast.uc.cn/s/ff00aa")!!.platform)
        // 夸克不带 pan 子域
        assertEquals("enc123", ShareLinkParser.parse("https://quark.cn/s/enc123")!!.shareId)
        // 百度 yun 子域 / 老式 share/init?surl= 形态
        assertEquals("xyz", ShareLinkParser.parse("https://yun.baidu.com/s/1xyz?pwd=aaaa")!!.shareId)
        assertEquals("qq11ww", ShareLinkParser.parse("https://pan.baidu.com/share/init?surl=qq11ww")!!.shareId)
        // 139 不带 shareweb 的短形态
        assertEquals("abcDEF", ShareLinkParser.parse("https://yun.139.com/w/i/abcDEF")!!.shareId)
    }

    @Test
    fun picksShareLinkAfterUnrelatedLinks() {
        // 文案里先出现群链接/二维码页，再出现真正的分享链接：必须继续往后找，不能只看第一条 URL
        val text = "交流群 https://qm.qq.com/cgi-bin/qm/qr?k=abc 夸克网盘 https://pan.quark.cn/s/abc123"
        val parsed = ShareLinkParser.parse(text)!!
        assertEquals(SharePlatform.QUARK, parsed.platform)
        assertEquals("abc123", parsed.shareId)
    }

    @Test
    fun decodesPercentEncodedShareText() {
        val parsed = ShareLinkParser.parse(
            "https%3A%2F%2Fpan.quark.cn%2Fs%2Fenc123%20%E6%8F%90%E5%8F%96%E7%A0%81%EF%BC%9Aab12"
        )!!
        assertEquals(SharePlatform.QUARK, parsed.platform)
        assertEquals("enc123", parsed.shareId)
        assertEquals("ab12", parsed.pwd)
    }

    @Test
    fun readsPasswordFromFragment() {
        val parsed = ShareLinkParser.parse("https://pan.xunlei.com/s/VN_abc-123#pwd=x9k2")!!
        assertEquals("x9k2", parsed.pwd)
    }

}
