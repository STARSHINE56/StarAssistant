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

package com.yunx.app.data.download.magnet

import com.yunx.app.data.download.MagnetLink
import java.security.MessageDigest
import java.util.Locale

/** 种子里的一个文件：`path` 是相对种子根目录的路径（多文件种子用 `/` 拼接，单文件种子就是文件名） */
data class TorrentEntry(val path: String, val length: Long)

/**
 * `.torrent` 文件的元数据（只看下载要用到的部分：名字、文件清单、总长、tracker）。
 *
 * [infoHashHex] 一定是**现算**的：用原始字节里 `info` 键对应区间做 SHA-1，而不是把解码结果
 * 重新编码后再算 —— bencode 的「重新编码」在键排序、字符串编码上可能与原始文件有细微差别，
 * 算出来的 hash 就跟磁力链接里的 `btih` 对不上，校验会误判成「缓存站点给错种子」。
 */
data class TorrentMeta(
    /** 种子名：多文件种子是顶级目录名，单文件种子是文件名 */
    val name: String,
    /** 40 位大写十六进制 info hash */
    val infoHashHex: String,
    val pieceLength: Long,
    val pieceCount: Int,
    /** 文件清单（单文件种子也有一条） */
    val entries: List<TorrentEntry>,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val comment: String
) {
    /** 是否多文件种子（落盘是「下载目录/种子名/...」的目录结构） */
    val isMultiFile: Boolean
        get() = entries.size > 1 || (entries.size == 1 && entries[0].path != name)

    /** 所有文件字节数之和（磁力在元数据到手前拿不到这个值，进度条只能转圈） */
    val totalLength: Long
        get() = entries.sumOf { it.length }

    /**
     * 由元数据反推一条磁力链接（导入 `.torrent` 文件后走磁力下载链路用）。
     * `dn` 用种子名；tracker 最多带 8 个 —— 链接长度有上限，全塞进去会被引擎/系统截断。
     */
    fun magnetLink(): String {
        val out = StringBuilder("magnet:?xt=urn:btih:")
        out.append(infoHashHex.lowercase(Locale.ROOT))
        out.append("&dn=").append(MagnetLink.encodeComponent(name))
        trackers.take(8).forEach { out.append("&tr=").append(MagnetLink.encodeComponent(it)) }
        return out.toString()
    }
}

/**
 * `.torrent` 字节 → [TorrentMeta]。
 *
 * 校验策略（宁可解析失败也不给出错的元数据）：
 * ① 顶层必须是字典、必须有 `info` 字典、`info` 里必须有 `name`；
 * ② 多文件种子要求每个 `files[i]` 都有非空 `path` 与非负 `length`；
 * ③ `pieces` 长度必须是 20 的整数倍（每个 piece 的 SHA-1 占 20 字节）—— 长度对不上说明文件被截断，
 *    这种种子交给引擎也只会下出坏文件，不如提前判定不可用。
 */
object TorrentParser {

    /** 单个种子文件的大小上限：真实种子（哪怕带 2 万集文件清单）远小于这个数，超过一律当异常 */
    const val MAX_BYTES: Int = 8 * 1024 * 1024

    /** 解析失败返回 null */
    fun parse(bytes: ByteArray): TorrentMeta? = runCatching {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        val (root, span) = Bencode.decodeDocument(bytes)
        val dict = root as? Map<*, *> ?: return null
        val info = dict["info"] as? Map<*, *> ?: return null
        val hash = span?.let { sha1Hex(bytes, it) } ?: return null
        val name = Bencode.text(info["name"]).trim().ifBlank { "torrent_${hash.take(8)}" }
        val pieceLength = Bencode.long(info["piece length"])
        val pieces = info["pieces"] as? ByteArray ?: ByteArray(0)
        if (pieces.size % 20 != 0) return null
        val entries = entriesOf(info, name) ?: return null
        TorrentMeta(
            name = name,
            infoHashHex = hash,
            pieceLength = pieceLength,
            pieceCount = pieces.size / 20,
            entries = entries,
            trackers = trackersOf(dict),
            webSeeds = webSeedsOf(dict, info),
            comment = Bencode.text(dict["comment"]).trim()
        )
    }.getOrNull()

    /** 只算 info hash（不需要完整元数据时用，如校验缓存站点返回的种子对不对） */
    fun infoHashHex(bytes: ByteArray): String? = runCatching {
        val (_, span) = Bencode.decodeDocument(bytes)
        span?.let { sha1Hex(bytes, it) }
    }.getOrNull()

    private fun entriesOf(info: Map<*, *>, name: String): List<TorrentEntry>? {
        val files = info["files"] as? List<*>
        if (files == null) {
            // 单文件种子：info.length 是唯一的文件长度
            val length = Bencode.long(info["length"])
            if (length < 0) return null
            return listOf(TorrentEntry(name, length))
        }
        val out = ArrayList<TorrentEntry>(files.size)
        for (item in files) {
            val file = item as? Map<*, *> ?: return null
            val length = Bencode.long(file["length"])
            if (length < 0) return null
            val parts = (file["path"] as? List<*>).orEmpty()
                .map { Bencode.text(it).trim() }
                .filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            out.add(TorrentEntry(parts.joinToString("/"), length))
        }
        return out.ifEmpty { null }
    }

    /** tracker：`announce` 单个 + `announce-list`（列表的列表，BEP-12），去重保序 */
    private fun trackersOf(dict: Map<*, *>): List<String> {
        val out = LinkedHashSet<String>()
        Bencode.text(dict["announce"]).trim().takeIf { it.isNotEmpty() }?.let(out::add)
        val announceList = dict["announce-list"] as? List<*> ?: emptyList<Any>()
        for (tier in announceList) {
            when (tier) {
                is List<*> -> tier.forEach { item ->
                    Bencode.text(item).trim().takeIf { it.isNotEmpty() }?.let(out::add)
                }
                // 有的站点把 announce-list 写成平铺的字符串列表（不合规范但要兼容）
                else -> Bencode.text(tier).trim().takeIf { it.isNotEmpty() }?.let(out::add)
            }
        }
        return out.toList()
    }

    /** HTTP 种子（BEP-19 `url-list`）：单字符串或字符串列表 */
    private fun webSeedsOf(dict: Map<*, *>, info: Map<*, *>): List<String> {
        val raw = info["url-list"] ?: dict["url-list"] ?: return emptyList()
        val candidates = when (raw) {
            is List<*> -> raw
            else -> listOf(raw)
        }
        return candidates.map { Bencode.text(it).trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()
    }

    /** 对 [span] 指定的**原始字节区间**（闭区间）做 SHA-1，输出大写十六进制 */
    private fun sha1Hex(bytes: ByteArray, span: IntRange): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(bytes, span.first, span.last - span.first + 1)
        val out = StringBuilder(40)
        for (b in digest.digest()) {
            val v = b.toInt() and 0xFF
            out.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0F])
        }
        return out.toString()
    }

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()
}
