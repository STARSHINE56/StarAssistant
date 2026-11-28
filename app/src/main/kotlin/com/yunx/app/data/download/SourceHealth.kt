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
 * 多源分片的「源健康」状态：某条直链坏了就临时把它从轮转里摘出去。
 *
 * 解决的问题：多账号分片下载时，某个账号的临时直链提前过期（401/403）或被 CDN 针对性限流，
 * 分片还是会按槽位表分给它 —— 每一片都要走一遍「请求 → 失败 → 刷新直链 → 重试」，
 * 任务末尾就会一直看到「临时下载链接失效，准备刷新」，重试次数被白烧掉。
 *
 * 策略（与 aria2 的 server-stat 降权同类，但按「连续失败」而不是平均速度）：
 * - 直链过期（401/403/404/410）：重试同一条直链没有意义，**立即**冷却 [cooldownMs]；
 * - 普通失败：连续攒够 [failureThreshold] 次才冷却，避免一次网络抖动就把好源摘掉；
 * - 成功一次就把计数清零；
 * - 冷却到期自动恢复，不需要外部清理；
 * - 全部源都在冷却时挑「最早恢复」的那条，宁可再试一次，也不能无源可用。
 *
 * 全部方法线程安全：分片是并发下发的，多个 worker 会同时读写。
 */
internal class SourceHealth(
    private val sourceCount: Int,
    private val failureThreshold: Int = 2,
    private val cooldownMs: Long = 30_000L
) {
    private val failures = IntArray(sourceCount.coerceAtLeast(0))
    private val disabledUntil = LongArray(sourceCount.coerceAtLeast(0))
    private val lock = Any()

    /** 这条状态表对应的源数量：任务重试时源数可能变化，调用方据此判断是否要重建 */
    val count: Int get() = sourceCount

    fun isAvailable(index: Int, now: Long = System.currentTimeMillis()): Boolean {
        synchronized(lock) {
            if (index !in 0 until sourceCount) return false
            return disabledUntil[index] <= now
        }
    }

    /**
     * 从 [preferred] 开始环形找第一条可用源。
     * 全都在冷却时返回最早恢复的那条 —— 至少不会一直卡在最差的那条源上。
     */
    fun pick(preferred: Int, now: Long = System.currentTimeMillis()): Int {
        if (sourceCount <= 1) return 0
        synchronized(lock) {
            val start = preferred.coerceIn(0, sourceCount - 1)
            for (step in 0 until sourceCount) {
                val index = (start + step) % sourceCount
                if (disabledUntil[index] <= now) return index
            }
            var earliest = start
            for (index in 0 until sourceCount) {
                if (disabledUntil[index] < disabledUntil[earliest]) earliest = index
            }
            return earliest
        }
    }

    /** 分片成功：把这条源的历史失败一笔勾销 */
    fun onSuccess(index: Int) {
        synchronized(lock) {
            if (index !in 0 until sourceCount) return
            failures[index] = 0
            disabledUntil[index] = 0
        }
    }

    /** 分片失败（非直链过期的普通失败）：连续攒够阈值才冷却 */
    fun onFailure(index: Int, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            if (index !in 0 until sourceCount) return
            failures[index]++
            if (failures[index] >= failureThreshold) {
                failures[index] = 0
                disabledUntil[index] = now + cooldownMs
            }
        }
    }

    /** 直链过期：重试同一条直链没有意义，直接进冷却 */
    fun onExpired(index: Int, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            if (index !in 0 until sourceCount) return
            failures[index] = 0
            disabledUntil[index] = now + cooldownMs
        }
    }

    /** 调试日志用：每条源当前是正常还是冷却中（附剩余秒数） */
    fun describe(now: Long = System.currentTimeMillis()): String {
        synchronized(lock) {
            if (sourceCount <= 0) return "-"
            val parts = ArrayList<String>(sourceCount)
            for (index in 0 until sourceCount) {
                val left = disabledUntil[index] - now
                parts += if (left > 0) "#$index 冷却${(left + 999) / 1000}s" else "#$index 正常"
            }
            return parts.joinToString(" ")
        }
    }
}
