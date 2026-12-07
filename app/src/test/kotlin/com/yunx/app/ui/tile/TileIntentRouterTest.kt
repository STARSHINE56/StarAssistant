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

package com.yunx.app.ui.tile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 磁贴剪贴板路由的纯 JVM 单测：覆盖剪贴板里可能出现的各种文本形态。
 *
 * 这些 parser 全部只依赖 JDK（无 android / okhttp），所以能直接在本机跑。
 */
class TileIntentRouterTest {

    private fun addUrl(text: String?): String {
        val target = TileIntentRouter.target(text)
        assertTrue("期望 AddDownload，实际 $target", target is TileTarget.AddDownload)
        return (target as TileTarget.AddDownload).url
    }

    private fun resolveText(text: String?): String {
        val target = TileIntentRouter.target(text)
        assertTrue("期望 Resolve，实际 $target", target is TileTarget.Resolve)
        return (target as TileTarget.Resolve).text
    }

    @Test
    fun blankTextAsksForManualInput() {
        assertEquals(TileTarget.EmptyAdd, TileIntentRouter.target(null))
        assertEquals(TileTarget.EmptyAdd, TileIntentRouter.target(""))
        assertEquals(TileTarget.EmptyAdd, TileIntentRouter.target("   \n\t "))
    }

    @Test
    fun plainTextWithoutLinkAsksForManualInput() {
        assertEquals(TileTarget.EmptyAdd, TileIntentRouter.target("今天天气不错，随便说两句"))
    }

    @Test
    fun magnetLinkGoesStraightToDownload() {
        val magnet = "magnet:?xt=urn:btih:D160B8D8EA35A5B4E52837468FC8F03D55CEF1F7&dn=ubuntu"
        assertEquals(magnet, addUrl(magnet))
    }

    @Test
    fun magnetLinkWithChinesePrefixStillDetected() {
        val magnet = "magnet:?xt=urn:btih:0123456789ABCDEF0123456789ABCDEF01234567"
        assertEquals(magnet, addUrl("【资源】$magnet 复制打开"))
    }

    @Test
    fun panShareLinkGoesToResolve() {
        // Resolve 传整段原文：提取码等信息由解析页自己从原文里取，路由层不裁剪
        val url = "https://pan.quark.cn/s/abcdef123456"
        val target = TileIntentRouter.target("看看这个 $url 提取码 1234")
        assertTrue("期望 Resolve，实际 $target", target is TileTarget.Resolve)
        assertTrue((target as TileTarget.Resolve).text.contains(url))
    }

    @Test
    fun videoLinkGoesToResolve() {
        resolveText("https://v.douyin.com/iRNBho6u/")
    }

    @Test
    fun githubRepoGoesToResolve() {
        assertEquals("https://github.com/CYQawa/YunX", resolveText("https://github.com/CYQawa/YunX"))
    }

    @Test
    fun githubReleaseAssetGoesStraightToDownload() {
        val url = "https://github.com/CYQawa/YunX/releases/download/v1.3.1/yunx.apk"
        assertEquals(url, addUrl(url))
    }

    @Test
    fun rawContentGoesStraightToDownload() {
        val url = "https://raw.githubusercontent.com/CYQawa/YunX/master/README.md"
        assertEquals(url, addUrl(url))
    }

    @Test
    fun plainHttpFileGoesStraightToDownload() {
        val url = "https://example.com/files/archive.zip"
        assertEquals(url, addUrl(url))
    }

    @Test
    fun trailingChinesePunctuationIsTrimmed() {
        // 剪贴板常见形态：链接后面跟中文句号
        assertEquals("https://example.com/files/a.zip", addUrl("下载地址：https://example.com/files/a.zip。"))
    }

    @Test
    fun c139CommandGoesToResolve() {
        resolveText("复制这段内容打开移动云盘 /*abcDEF123:/ 提取码：8x7y")
    }

    @Test
    fun xunleiShareLinkGoesToResolve() {
        val url = "https://pan.xunlei.com/s/VNabcdefg12345?pwd=8x7y"
        assertEquals("看看 $url", resolveText("看看 $url"))
    }
}
