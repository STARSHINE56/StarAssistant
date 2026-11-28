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

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** bencode 数据不合法（截断 / 非法前缀 / 长度越界）时抛出；解析种子一律走 [Bencode.decodeOrNull] 兜住 */
internal class BencodeException(message: String) : Exception(message)

/**
 * Bencode 解码器：`.torrent` 文件、DHT 元数据（ut_metadata）都是这套编码。
 *
 * 为什么自己写而不是引第三方库（如 ttorrent / libtorrent4j）：
 * ① 只需要**解码**，编码三分支都没有用；本仓库 56MB 的 Gopeed .so 已经够重，不再为一个
 *    「读种子文件」引依赖；
 * ② 解码规则极简单（四种类型），但坑集中在**边界**上：字符串长度可能越界、整数可能有前导零、
 *    嵌套可能被截断 —— 这些都是种子文件被截、被站点改坏时的真实形状，必须逐字节校验，
 *    不能让 `String(bytes)` 这种宽松转换把脏数据吞进去（否则 info hash 算出来是错的）。
 *
 * 类型映射：`i`→[Long]、`<len>:`→[ByteArray]、`l`→[List]、`d`→[Map]（键为 UTF-8 [String]）。
 * 键一律按 UTF-8 解码：bencode 只规定键是「字节串」，而种子里的键全是 ASCII 字面量
 * （`info`/`name`/`files`/`piece length`…），非法字节用替换字符兜底，不会抛。
 */
internal object Bencode {

    /** 解码一段 bencode 字节（顶层值可以是整数/字符串/列表/字典） */
    fun decode(bytes: ByteArray): Any = BencodeReader(bytes).readDocument()

    /** 解码后连同「顶层字典里 `info` 键对应值的原始字节区间」一起返回（算 info hash 用） */
    fun decodeDocument(bytes: ByteArray): Pair<Any, IntRange?> {
        val reader = BencodeReader(bytes)
        val value = reader.readDocument()
        return value to reader.infoSpan
    }

    /** 解码失败返回 null（种子文件不可信，解析失败是常态而不是异常） */
    fun decodeOrNull(bytes: ByteArray): Any? = runCatching { decode(bytes) }.getOrNull()

    /** 把解码结果当字符串看（[ByteArray] 按 UTF-8 严格解码，失败回退 GB18030 再回退 ISO-8859-1） */
    fun text(value: Any?): String = when (value) {
        is ByteArray -> textOf(value)
        null -> ""
        else -> value.toString()
    }

    /** 整数字段（缺省/类型不符时给 0） */
    fun long(value: Any?): Long = when (value) {
        is Long -> value
        is Int -> value.toLong()
        else -> 0L
    }

    /**
     * 字节串转文本。种子里的 `name`/`path` 历史上有三种编码：UTF-8（绝大多数）、
     * GB18030/GBK（早年国内站点）、以及被站点二次编码过的怪物。这里按「严格 UTF-8 →
     * GB18030 → ISO-8859-1」逐级降级：严格解码能识别出「看着像 UTF-8 其实是 GBK」的字节，
     * 而 `String(bytes)` 的默认行为会把非法字节替换成 U+FFFD，导致中文名变成一串问号。
     */
    private fun textOf(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()?.let { return it }
        runCatching { String(bytes, charset("GB18030")) }.getOrNull()?.let { return it }
        return String(bytes, Charsets.ISO_8859_1)
    }
}

/**
 * 单遍字节扫描的解码器。`pos` 只增不减，所有读取都在 [buf] 边界内做检查。
 */
private class BencodeReader(private val buf: ByteArray) {

    private var pos = 0

    /** 当前嵌套深度：0=文档顶层，1=顶层字典内部……（用来只认最外层那个 `info`） */
    private var depth = 0

    /** 顶层字典 `info` 键对应值的原始字节区间（闭开区间 [first, last]），供 SHA-1 计算 */
    var infoSpan: IntRange? = null
        private set

    fun readDocument(): Any {
        if (buf.isEmpty()) throw BencodeException("bencode 内容为空")
        val value = readValue()
        if (pos != buf.size) throw BencodeException("bencode 尾部残留 ${buf.size - pos} 字节未解析")
        return value
    }

    private fun readValue(): Any {
        val b = peek()
        return when {
            b == 'i'.code -> readInteger()
            b == 'l'.code -> readList()
            b == 'd'.code -> readDictionary()
            b in '0'.code..'9'.code -> readByteString()
            b < 0 -> throw BencodeException("bencode 在偏移 $pos 处意外结束")
            else -> throw BencodeException(
                "bencode 在偏移 $pos 处遇到非法字节 0x" + (b and 0xFF).toString(16)
            )
        }
    }

    private fun readInteger(): Long {
        expect('i'.code, "整数缺少 'i' 前缀")
        val start = pos
        val negative = peek() == '-'.code
        if (negative) pos++
        val digitsStart = pos
        while (pos < buf.size && buf[pos] in '0'.code..'9'.code) pos++
        if (pos == digitsStart) throw BencodeException("bencode 整数缺少数字（偏移 $start）")
        val digits = String(buf, digitsStart, pos - digitsStart, Charsets.US_ASCII)
        if (digits.length > 1 && digits[0] == '0') throw BencodeException("bencode 整数有前导零（偏移 $start）")
        if (negative && digits == "0") throw BencodeException("bencode 出现 -0（偏移 $start）")
        expect('e'.code, "整数缺少 'e' 结尾")
        val value = digits.toLongOrNull() ?: throw BencodeException("bencode 整数越界（偏移 $start）")
        return if (negative) -value else value
    }

    private fun readByteString(): ByteArray {
        val start = pos
        while (pos < buf.size && buf[pos] in '0'.code..'9'.code) pos++
        if (pos == start) throw BencodeException("bencode 字符串缺少长度（偏移 $start）")
        val length = String(buf, start, pos - start, Charsets.US_ASCII).toIntOrNull()
            ?: throw BencodeException("bencode 字符串长度越界（偏移 $start）")
        expect(':'.code, "字符串长度后缺少 ':'")
        if (length < 0 || pos + length > buf.size) {
            throw BencodeException("bencode 字符串声明 $length 字节，超过剩余 ${buf.size - pos} 字节")
        }
        val from = pos
        pos += length
        return buf.copyOfRange(from, pos)
    }

    private fun readList(): List<Any> {
        expect('l'.code, "列表缺少 'l' 前缀")
        val out = ArrayList<Any>(4)
        while (true) {
            val b = peek()
            if (b < 0) throw BencodeException("bencode 列表在偏移 $pos 处被截断")
            if (b == 'e'.code) {
                pos++
                return out
            }
            out.add(readValue())
        }
    }

    private fun readDictionary(): Map<String, Any> {
        expect('d'.code, "字典缺少 'd' 前缀")
        depth++
        val out = LinkedHashMap<String, Any>(8)
        try {
            while (true) {
                val b = peek()
                if (b < 0) throw BencodeException("bencode 字典在偏移 $pos 处被截断")
                if (b == 'e'.code) {
                    pos++
                    return out
                }
                val keyStart = pos
                val key = Bencode.text(readByteString())
                if (out.containsKey(key)) throw BencodeException("bencode 字典键重复：$key")
                val valueStart = pos
                val value = readValue()
                val valueEnd = pos - 1
                // 只有「顶层字典里的 info」才是种子元数据本体：它的原始字节直接决定 info hash
                if (depth == 1 && key == "info" && infoSpan == null) {
                    infoSpan = valueStart..valueEnd
                }
                if (valueStart == keyStart) throw BencodeException("bencode 字典键 $key 缺少值")
                out[key] = value
            }
        } finally {
            depth--
        }
    }

    private fun peek(): Int = if (pos < buf.size) buf[pos].toInt() and 0xFF else -1

    private fun expect(code: Int, message: String) {
        if (peek() != code) throw BencodeException("$message（偏移 $pos）")
        pos++
    }
}
