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

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 磁力链接（`magnet:?xt=urn:btih:...`）的识别与信息提取。
 *
 * 为什么是纯字符串实现、不用 `android.net.Uri`：
 * ① 磁力链接不是 URL —— 它没有 authority，`?` 后面是一串 `&` 连接的参数（`dn` 里还可能带空格），
 *    Android 的 Uri 会把它拆得七零八落；
 * ② JVM 单测里 `android.net.Uri` 是空壳（`unitTests.isReturnDefaultValues = true` ⇒ 方法全返回
 *    null/0），用 Uri 写的解析逻辑**根本测不了**（见 Agent.md §4）。这里只用 JDK 的 URLDecoder。
 *
 * 只做「够用」的解析：识别 scheme、取 `dn`（显示名）、取 `xt=urn:btih:` 的 info hash。
 * 真正的种子名与文件列表由 Gopeed 引擎解析出元数据后给出（见 GopeedEngine.taskDetail），不在这里猜。
 */
object MagnetLink {

    private const val SCHEME = "magnet:"

    /** 磁力的 info hash：`xt=urn:btih:<40 位 hex 或 32 位 base32>` */
    private val BTIH = Regex("(?i)xt=urn:btih:([A-Za-z0-9]+)")

    /** `dn` 里的换行/制表符：显示名要进通知栏与列表，先压成空格 */
    private val BLANK_CHARS = Regex("[\\r\\n\\t]+")

    /** 显示名上限：`dn` 可能很长（有的站点把简介都塞进去），截断后 UI 与通知栏才不会被撑爆 */
    private const val MAX_NAME_CHARS = 80

    /** base32 → hex 用的查表（避免 `%02X`.format 在逐字节循环里反复创建 Formatter） */
    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    /** 是不是磁力链接（大小写不敏感，允许前后空白；只有 `magnet:` 光杆不算） */
    fun isMagnet(url: String): Boolean {
        val text = url.trim()
        return text.length > SCHEME.length && text.regionMatches(0, SCHEME, 0, SCHEME.length, ignoreCase = true)
    }

    /**
     * 任务的显示名：优先 `dn=`（磁力自带的显示名），没有就用 info hash 前 8 位占位。
     *
     * ★ 只用于「元数据到手前」的界面/通知显示：磁力在解析出元数据之前拿不到真正的种子名，
     *   下完后会用引擎给的真实名字覆盖（见 DownloadManager.completeEngineTask）。
     */
    fun displayName(url: String): String {
        val dn = param(url, "dn").replace(BLANK_CHARS, " ").trim()
        if (dn.isNotEmpty()) return dn.take(MAX_NAME_CHARS)
        val hash = infoHash(url)
        return if (hash.length >= 8) "磁力_${hash.take(8)}" else "磁力任务"
    }

    /** info hash（统一大写，取不到返回空串）；仅用于显示与日志，不参与去重 */
    fun infoHash(url: String): String =
        BTIH.find(url)?.groupValues?.get(1)?.uppercase().orEmpty()

    /**
     * 磁力链接里**不需要网络、不需要引擎**就能读到的全部信息。
     *
     * 加这一层的原因：`btih` 是判断「这条磁力是什么」的唯一凭据，`tr`/`ws` 决定能不能连上做种者，
     * 用户粘一条磁力进对话框时，这些字段本该立刻可见；而种子名/文件清单要靠元数据（要么等引擎
     * 连上 DHT 解析，要么从种子缓存站点取 `.torrent`），属于第二步。
     */
    data class MagnetInfo(
        /** 40 位大写十六进制 info hash（`btih` 写成 base32 时会先转成 hex） */
        val infoHashHex: String,
        /** 显示名：`dn=` 或 `磁力_<hash 前 8 位>` */
        val displayName: String,
        /** tracker 列表（`tr=`，可能多个） */
        val trackers: List<String>,
        /** HTTP 种子（`ws=`，BEP-19） */
        val webSeeds: List<String>,
        /** `xl=` 声明的精确字节数（多数磁力没有这个参数，缺失时为 0） */
        val exactLength: Long
    )

    /** 解析磁力参数；不是磁力或没有有效 `btih` 时返回 null */
    fun parse(url: String): MagnetInfo? {
        if (!isMagnet(url)) return null
        val hash = normalizedInfoHash(url)
        if (hash.isEmpty()) return null
        return MagnetInfo(
            infoHashHex = hash,
            displayName = displayName(url),
            trackers = params(url, "tr"),
            webSeeds = params(url, "ws"),
            exactLength = param(url, "xl").toLongOrNull()?.takeIf { it > 0 } ?: 0L
        )
    }

    /**
     * 归一化后的 info hash：40 位 hex 直接大写；32 位 base32（老磁力常见）转成 hex；其余返回空串。
     * 用于「同一个种子不同写法」的去重与缓存站点查询（那些站点只认 40 位 hex）。
     */
    fun normalizedInfoHash(url: String): String {
        val raw = infoHash(url)
        return when (raw.length) {
            40 -> raw.uppercase()
            32 -> base32ToHex(raw).orEmpty()
            else -> ""
        }
    }

    /** 拼磁力链接时对 `dn`/`tr` 做 percent-encoding（空格必须写成 %20，`+` 会被当成字面加号） */
    fun encodeComponent(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8").replace("+", "%20") }.getOrDefault(value)

    /**
     * 32 位 base32 → 20 字节 → 40 位 hex。
     * base32 字母表是 RFC 4648 的 A-Z + 2-7（info hash 不含填充符 `=`）。
     */
    private fun base32ToHex(raw: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0
        var bits = 0
        val out = ByteArray(20)
        var outPos = 0
        for (ch in raw.uppercase()) {
            val index = alphabet.indexOf(ch)
            if (index < 0) return null
            buffer = (buffer shl 5) or index
            bits += 5
            if (bits >= 8) {
                bits -= 8
                if (outPos >= out.size) return null
                out[outPos++] = ((buffer ushr bits) and 0xFF).toByte()
            }
        }
        if (outPos != out.size) return null
        val hex = StringBuilder(40)
        for (b in out) {
            val v = b.toInt() and 0xFF
            hex.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0F])
        }
        return hex.toString()
    }

    /** 取某个键的**全部**取值（`tr` 可以重复出现多次；`dn` 只认第一个） */
    private fun params(url: String, key: String): List<String> {
        val query = url.substringAfter('?', "")
        if (query.isBlank()) return emptyList()
        val out = ArrayList<String>()
        for (part in query.split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            if (!part.substring(0, eq).equals(key, ignoreCase = true)) continue
            decode(part.substring(eq + 1)).trim().takeIf { it.isNotEmpty() }?.let(out::add)
        }
        return out
    }

    /** 取第一个 `key=value` 参数的值（`dn` 理论上唯一，出现多次也只认第一个） */
    private fun param(url: String, key: String): String {
        val query = url.substringAfter('?', "")
        if (query.isBlank()) return ""
        for (part in query.split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            if (!part.substring(0, eq).equals(key, ignoreCase = true)) continue
            return decode(part.substring(eq + 1)).trim()
        }
        return ""
    }

    /**
     * 磁力参数是 percent-encoding（空格写作 `%20`）：这里把 `+` 按**字面**处理，
     * 真正的 `+`（文件名里很常见）才不会被当成空格吃掉。
     */
    private fun decode(value: String): String = runCatching {
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    }.getOrDefault(value)

    /** 是不是 ed2k 电驴链接（`ed2k://|file|...`） */
    fun isEd2k(url: String): Boolean {
        val text = url.trim()
        return text.length > 7 && text.regionMatches(0, "ed2k://", 0, 7, ignoreCase = true)
    }

    /** 是否为 P2P 链接（磁力或 ed2k） */
    fun isP2pLink(url: String): Boolean = isMagnet(url) || isEd2k(url)

    /** 从 ed2k://|file|<name>|<size>|<hash>|/ 提取文件名 */
    fun ed2kDisplayName(url: String): String {
        val parts = url.trim().split('|')
        val raw = if (parts.size >= 4 && parts[1].equals("file", ignoreCase = true)) {
            decode(parts[2]).replace(BLANK_CHARS, " ").trim()
        } else ""
        return raw.ifBlank { "电驴任务" }.take(MAX_NAME_CHARS)
    }

    /** 从 ed2k 链接提取文件大小（字节），解析失败返回 0 */
    fun ed2kSize(url: String): Long {
        val parts = url.trim().split('|')
        return if (parts.size >= 4 && parts[1].equals("file", ignoreCase = true)) {
            parts[3].toLongOrNull()?.takeIf { it > 0L } ?: 0L
        } else 0L
    }

    /** 为磁力链接附加额外 BT Tracker（去重，避免重复拼接） */
    fun appendTrackers(url: String, extraTrackers: List<String>): String {
        if (!isMagnet(url) || extraTrackers.isEmpty()) return url
        val existing = params(url, "tr").map { it.lowercase() }.toHashSet()
        val toAdd = extraTrackers
            .map { it.trim() }
            .filter { it.startsWith("udp://") || it.startsWith("http://") || it.startsWith("https://") || it.startsWith("wss://") }
            .filter { existing.add(it.lowercase()) }
        if (toAdd.isEmpty()) return url
        val sep = if (url.contains('?')) "&" else "?"
        return url + sep + toAdd.joinToString("&") { "tr=${encodeComponent(it)}" }
    }

}
