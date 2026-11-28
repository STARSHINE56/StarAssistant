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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多源分片调度表：只验证「槽位分配」这一层纯逻辑，不碰网络与文件。 */
class SourceQualityTest {

    /** 统计每个源各占多少槽 */
    private fun counts(slots: IntArray, sources: Int): IntArray =
        IntArray(sources) { index -> slots.count { it == index } }

    @Test
    fun `单源与空输入都退化为只用一个源`() {
        assertEquals(listOf(0), SourceQuality.slots(emptyList<Long?>()).toList())
        assertEquals(listOf(0), SourceQuality.slots(listOf<Long?>(1000L)).toList())
    }

    @Test
    fun `全部测速失败时保持均匀轮转`() {
        // 一条都没测出来：不要拿猜测去改调度，与改造前的 (offset/chunkSize) % n 完全一致
        assertEquals(listOf(0, 1, 2), SourceQuality.slots(listOf(null, null, null)).toList())
        // 速率非正数也算未知
        assertEquals(listOf(0, 1), SourceQuality.slots(listOf(0L, -5L)).toList())
    }

    @Test
    fun `速率相同的两源各占一半`() {
        val slots = SourceQuality.slots(listOf(1_000L, 1_000L))
        assertEquals(16, slots.size)
        assertEquals(listOf(8, 8), counts(slots, 2).toList())
    }

    @Test
    fun `慢源少分片但不会被踢出`() {
        // 10:1 的两条源：快源拿绝大多数槽，慢源至少保留一槽（它可能只是探测瞬间被抖动影响）
        val slots = SourceQuality.slots(listOf(1_000_000L, 100_000L))
        val counts = counts(slots, 2)
        assertTrue("快源应占明显多数，实际=${counts.toList()}", counts[0] > counts[1] * 3)
        assertTrue("慢源必须仍有分片，实际=${counts.toList()}", counts[1] >= 1)
        assertEquals(16, slots.size)
    }

    @Test
    fun `三源按速率比例分配槽位`() {
        val counts = counts(SourceQuality.slots(listOf(400L, 200L, 100L)), 3)
        assertTrue("应按 4:2:1 递减，实际=${counts.toList()}", counts[0] > counts[1] && counts[1] > counts[2])
        val total = counts.sum()
        assertEquals(24, total)
        // 允许取整误差：快源占比应落在 50%~65% 之间（理论 4/7 ≈ 57%）
        val fastRatio = counts[0].toDouble() / total
        assertTrue("快源占比=${fastRatio}", fastRatio in 0.5..0.65)
    }

    @Test
    fun `未知速率的源与已知源混排时仍分到少量槽`() {
        val counts = counts(SourceQuality.slots(listOf(2_000_000L, null, 1_000_000L)), 3)
        assertEquals(24, counts.sum())
        assertTrue("未知源应有槽位，实际=${counts.toList()}", counts[1] >= 1)
        assertTrue("最快源应最多，实际=${counts.toList()}", counts[0] > counts[2])
    }

    @Test
    fun `槽位表交错排列不会出现整段都压在一个源上`() {
        // 平滑加权轮转的意义：权重 2:1 时应当 0,1,0,0,1,0… 这样散开，
        // 而不是 0,0,…,0,1,1（那样前半段所有分片都压在同一个源上，突发流量毫无改善）。
        val slots = SourceQuality.slots(listOf(2_000L, 1_000L))
        for (i in 2 until slots.size) {
            val same = slots[i] == slots[i - 1] && slots[i] == slots[i - 2]
            assertTrue("第 ${i - 2}..$i 槽连续同源：${slots.toList()}", !same)
        }
        // 慢源不能全被排到末尾：前四槽里就要出现
        assertTrue("前四槽=${slots.take(4).toList()}", slots.take(4).contains(1))
    }

    @Test
    fun `极端权重差也不会让槽位表退化成只有一条源`() {
        val slots = SourceQuality.slots(listOf(1_000_000_000L, 1L))
        assertEquals(16, slots.size)
        assertTrue("两条源都应出现，实际=${slots.toList()}", slots.toSet().size == 2)
    }

    @Test
    fun `槽位总数始终落在上限范围内`() {
        // 源数很多时不能无限拉长周期：分片序号对它取模，周期太长会让调度粒度失真
        val many = List(20) { 1_000L }
        assertEquals(64, SourceQuality.slots(many).size)
        // 两条源时下限 8 槽（不够 8 槽就没有交错空间）
        assertEquals(16, SourceQuality.slots(listOf(1L, 1L)).size)
    }
}
