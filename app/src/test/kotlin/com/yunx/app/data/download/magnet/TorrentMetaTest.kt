package com.yunx.app.data.download.magnet

import com.yunx.app.data.download.MagnetLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 磁力 / 种子解析的单测。
 *
 * 覆盖点都是「线上真会遇到的坏数据形状」：截断的种子、`pieces` 长度不对的种子、GBK 编码的文件名、
 * base32 写法的 btih、以及 bencode 边界（前导零 / 长度越界 / 尾部残留）。种子的 info hash 是
 * **对原始字节区间**做 SHA-1 算出来的，所以这里每个 fixture 的期望值都由同一份字节离线算出，
 * 一旦有人把「解码再重新编码」塞回 [TorrentParser]，这些断言会立刻失败。
 */
class TorrentMetaTest {

    // ── 测试用种子（离线生成，十六进制保存，避免依赖外部文件）──

    /** 单文件种子：announce + comment（中文）+ info{length,name,piece length,pieces} */
    private val singleTorrent = hex(
        "64383A616E6E6F756E636532353A687474703A2F2F742E6578616D706C652F616E6E6F756E6365373A636F6D6D656E74" +
            "31323AE6B58BE8AF95E7A78DE5AD90343A696E666F64363A6C656E677468693130323465343A6E616D65383A74657374" +
            "2E62696E31323A7069656365206C656E67746869313633383465363A70696563657332303A000102030405060708090A0B" +
            "0C0D0E0F101112136565"
    )
    private val singleInfoHash = "7D9036948416912A6339AF5535F0E28113F147C4"

    /** 多文件种子：announce + announce-list（两层）+ info{files, name, url-list} */
    private val multiTorrent = hex(
        "64383A616E6E6F756E636532353A687474703A2F2F742E6578616D706C652F616E6E6F756E636531333A616E6E6F756E6365" +
            "2D6C6973746C6C32353A687474703A2F2F612E6578616D706C652F616E6E6F756E6365656C32373A7564703A2F2F622E65" +
            "78616D706C653A38302F616E6E6F756E63656565343A696E666F64353A66696C65736C64363A6C656E67746869313030" +
            "65343A706174686C353A612E747874656564363A6C656E6774686932303065343A706174686C333A737562353A622E62" +
            "696E656565343A6E616D65373A6469726E616D6531323A7069656365206C656E67746869313633383465363A70696563" +
            "657334303A000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F2021222324252627383A75" +
            "726C2D6C6973746C32393A68747470733A2F2F6D6972726F722E6578616D706C652F66696C65732F656565"
    )
    private val multiInfoHash = "EBA77AC3E3771F8E8A5B26CA0414152EFA4F249B"

    /** 名字用 GBK 编码的老种子（国内站点常见）：name 字节 B2E2CAD42E62696E = "测试.bin" */
    private val gbkTorrent = hex(
        "64343A696E666F64363A6C656E677468693130323465343A6E616D65383AB2E2CAD42E62696E31323A706965636520" +
            "6C656E67746869313633383465363A70696563657332303A" +
            "0000000000000000000000000000000000000000" +
            "6565"
    )
    private val gbkInfoHash = "2B1410D3348F67E89D23160AA5687810F682DE3E"

    /** pieces 不是 20 的整数倍：文件被截断的典型形状 */
    private val badPiecesTorrent = hex(
        "64343A696E666F64363A6C656E677468693130323465343A6E616D65343A612E62696E31323A7069656365206C65" +
            "6E67746869313633383465363A70696563657331393A000000000000000000000000000000000000006565"
    )

    @Test
    fun `单文件种子解析出名字 大小 tracker 与现算的 info hash`() {
        val meta = TorrentParser.parse(singleTorrent)
        assertNotNull(meta)
        meta!!
        assertEquals(singleInfoHash, meta.infoHashHex)
        assertEquals("test.bin", meta.name)
        assertEquals(1, meta.entries.size)
        assertEquals("test.bin", meta.entries[0].path)
        assertEquals(1024L, meta.entries[0].length)
        assertEquals(1024L, meta.totalLength)
        assertEquals(16384L, meta.pieceLength)
        assertEquals(1, meta.pieceCount)
        assertEquals(listOf("http://t.example/announce"), meta.trackers)
        assertEquals("测试种子", meta.comment)
        assertFalse(meta.isMultiFile)
    }

    @Test
    fun `多文件种子解析出目录结构 tracker 列表与 HTTP 种子`() {
        val meta = TorrentParser.parse(multiTorrent)
        assertNotNull(meta)
        meta!!
        assertEquals(multiInfoHash, meta.infoHashHex)
        assertEquals("dirname", meta.name)
        assertEquals(listOf("a.txt", "sub/b.bin"), meta.entries.map { it.path })
        assertEquals(listOf(100L, 200L), meta.entries.map { it.length })
        assertEquals(300L, meta.totalLength)
        assertEquals(2, meta.pieceCount)
        assertEquals(
            listOf(
                "http://t.example/announce",
                "http://a.example/announce",
                "udp://b.example:80/announce"
            ),
            meta.trackers
        )
        assertEquals(listOf("https://mirror.example/files/"), meta.webSeeds)
        assertTrue(meta.isMultiFile)
    }

    @Test
    fun `GBK 文件名按 GB18030 回退解码 而不是变成问号`() {
        val meta = TorrentParser.parse(gbkTorrent)
        assertNotNull(meta)
        meta!!
        assertEquals("测试.bin", meta.name)
        assertEquals(gbkInfoHash, meta.infoHashHex)
    }

    @Test
    fun `pieces 长度不是 20 的倍数时判定不可用`() {
        assertNull(TorrentParser.parse(badPiecesTorrent))
    }

    @Test
    fun `截断的种子返回 null 而不是半个元数据`() {
        // 去掉末尾 2 字节：字典的 'e' 与最后一个键值都没了
        assertNull(TorrentParser.parse(singleTorrent.copyOf(singleTorrent.size - 2)))
        // 只剩前 40 字节：info 字典被拦腰截断
        assertNull(TorrentParser.parse(singleTorrent.copyOf(40)))
        assertNull(TorrentParser.parse(ByteArray(0)))
    }

    @Test
    fun `bencode 边界 前导零 负数零 长度越界 尾部残留 全部当脏数据`() {
        assertNull(Bencode.decodeOrNull("i03e".toByteArray()))
        assertNull(Bencode.decodeOrNull("i-0e".toByteArray()))
        assertNull(Bencode.decodeOrNull("5:abc".toByteArray()))
        assertNull(Bencode.decodeOrNull("i1ei2e".toByteArray()))
        assertNull(Bencode.decodeOrNull("le e".toByteArray()))
        // 合法基础类型仍然解得出来
        assertEquals(-12L, Bencode.decodeOrNull("i-12e".toByteArray()))
        assertEquals("abc", Bencode.text(Bencode.decodeOrNull("3:abc".toByteArray())!!))
        assertEquals(listOf(1L, 2L), Bencode.decodeOrNull("li1ei2ee".toByteArray()))
    }

    @Test
    fun `由种子反推的磁力链接能再解析回同一个 info hash 与种子名`() {
        val meta = TorrentParser.parse(multiTorrent)!!
        val magnet = meta.magnetLink()
        assertTrue(magnet.startsWith("magnet:?xt=urn:btih:" + multiInfoHash.lowercase()))
        val info = MagnetLink.parse(magnet)
        assertNotNull(info)
        assertEquals(multiInfoHash, info!!.infoHashHex)
        assertEquals("dirname", info.displayName)
        // trackers 全部带进链接（这里 3 个，未超过 8 个上限）
        assertEquals(meta.trackers, info.trackers)
    }

    @Test
    fun `磁力参数解析 归一化 base32 hash 并取出全部 tracker`() {
        val url = "magnet:?xt=urn:btih:PWIDNFEEC2ISUYZZV5KTL4HCQEJ7CR6E" +
            "&dn=ubuntu-24.04.3-desktop-amd64.iso" +
            "&tr=http%3A%2F%2Fa.example%2Fannounce" +
            "&tr=udp%3A%2F%2Fb.example%3A80%2Fannounce" +
            "&ws=https%3A%2F%2Fmirror.example%2Ffiles%2F" +
            "&xl=6345887744"
        val info = MagnetLink.parse(url)
        assertNotNull(info)
        info!!
        // base32（32 位）与 hex（40 位）是同一个 hash 的两种写法
        assertEquals(singleInfoHash, info.infoHashHex)
        assertEquals("ubuntu-24.04.3-desktop-amd64.iso", info.displayName)
        assertEquals(2, info.trackers.size)
        assertEquals(listOf("https://mirror.example/files/"), info.webSeeds)
        assertEquals(6345887744L, info.exactLength)
        // 40 位 hex 写法直接大写，不经过 base32 分支
        assertEquals(
            singleInfoHash,
            MagnetLink.parse("magnet:?xt=urn:btih:" + singleInfoHash.lowercase())!!.infoHashHex
        )
        // 没有 btih 的磁力解析不出参数
        assertNull(MagnetLink.parse("magnet:?dn=nohash"))
    }

    /** 十六进制字符串 → 字节数组（测试 fixture 用，奇数长度/非法字符直接失败） */
    private fun hex(value: String): ByteArray {
        val clean = value.filterNot { it.isWhitespace() }
        require(clean.length % 2 == 0) { "十六进制长度必须是偶数" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
