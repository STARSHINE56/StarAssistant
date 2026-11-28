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

/**
 * 多源分片的「源质量」调度。
 *
 * 背景：同一个文件的多条直链（不同账号/不同 CDN 节点）原先按分片序号**均匀轮转**分配。
 * 问题在于这些直链的速度往往差一个数量级 —— 网盘给非会员下发的限速节点实测能低到会员节点的
 * 1/10，而均分策略会照样把一半分片交给它，于是整体速度被最慢的那条源拖住，慢连接抢占也在
 * 反复给同一批分片换连接（浪费重试额度）。
 *
 * 做法参考 aria2 的 `server-stat` 多源调度与 nginx 的平滑加权轮转（smooth weighted
 * round-robin）：先对每条源实测一小段吞吐，再按吞吐比例生成一张「槽位表」，分片按槽位表取源。
 * 差别只在「哪一片用哪条直链」——分片区间与 plan.txt 一个字节都不动，断点续传完全不受影响。
 */
internal object SourceQuality {

    /** 探测失败/速度未知的源至少保留一槽（不彻底踢出：它可能只是探测瞬间被抖动影响） */
    private const val MIN_WEIGHT = 1L

    /** 每个源平均给几个槽：太小会让慢源的分片过于密集，太大则调度粒度无意义 */
    private const val SLOTS_PER_SOURCE = 8

    private const val MIN_SLOTS = 8
    private const val MAX_SLOTS = 64

    /**
     * 生成槽位表：`slots[i]` 是本轮该用的源下标，长度即轮转周期。
     *
     * - 全部探测失败（或只有一个源）：返回 `[0]` / `[0,1,2,...]`，即与改造前的均匀轮转完全一致；
     * - 有速率数据：按速率比例分槽，且用平滑加权轮转把同一源的槽位打散，避免连续几个分片压在同一源上。
     *
     * @param speeds 每个源的实测吞吐（字节/秒），`null` 或非正数表示探测失败
     */
    fun slots(speeds: List<Long?>): IntArray {
        if (speeds.size <= 1) return intArrayOf(0)
        val n = speeds.size
        val weights = speeds.map { speed -> speed?.takeIf { it > 0 } ?: MIN_WEIGHT }
        if (speeds.all { it == null || it <= 0 }) {
            // 一条源都没测出来：保持原有的均匀轮转，别拿猜测去改调度
            return IntArray(n) { it }
        }
        val slotCount = (n * SLOTS_PER_SOURCE).coerceIn(MIN_SLOTS, MAX_SLOTS)
        val counts = distribute(weights, slotCount)
        return smoothRoundRobin(counts)
    }

    /**
     * 把 [slotCount] 个槽按权重分给各源，每源至少 1 槽；余数用最大余数法补齐（多出来的槽给
     * 小数部分最大的那几个源，避免长期偏向固定下标）。
     */
    private fun distribute(weights: List<Long>, slotCount: Int): IntArray {
        val n = weights.size
        val counts = IntArray(n) { 1 }
        var remaining = slotCount - n
        if (remaining <= 0) return counts
        val sum = weights.sum().coerceAtLeast(1L)
        val exact = DoubleArray(n) { weights[it].toDouble() / sum.toDouble() * remaining }
        var assigned = 0
        for (i in 0 until n) {
            val floor = exact[i].toInt()
            counts[i] += floor
            assigned += floor
        }
        var leftover = remaining - assigned
        if (leftover > 0) {
            exact.indices
                .sortedWith(compareByDescending<Int> { exact[it] - exact[it].toInt() }.thenBy { it })
                .forEach { i ->
                    if (leftover > 0) {
                        counts[i]++
                        leftover--
                    }
                }
        }
        return counts
    }

    /**
     * nginx 的平滑加权轮转：每次挑「当前权重最大」的源出一槽，出完把它减去总权重。
     * 结果序列天然交错（权重 3:1 得到 A,B,A,A 这类分布，而不是 A,A,A,B）。
     */
    private fun smoothRoundRobin(counts: IntArray): IntArray {
        val n = counts.size
        val total = counts.sum().coerceAtLeast(1)
        val current = DoubleArray(n)
        val order = IntArray(total)
        for (slot in 0 until total) {
            var best = 0
            var bestValue = Double.NEGATIVE_INFINITY
            for (i in 0 until n) {
                current[i] += counts[i].toDouble()
                if (current[i] > bestValue) {
                    bestValue = current[i]
                    best = i
                }
            }
            order[slot] = best
            current[best] -= total.toDouble()
        }
        return order
    }
}
