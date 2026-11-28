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
 * 线程数学习器：从「同一平台、不同并发档位的实测吞吐」里推出该平台的饱和线程数。
 *
 * 为什么要学而不是写死：网盘 CDN 的限速策略有两类，最优线程数差一个数量级。
 * - **单连接已饱和型**（大厂 CDN 直链，如阿里云 OSS 回源）：实测 1 线程 15.9 MiB/s、
 *   8 线程 17.4 MiB/s、32 线程 16.5 MiB/s —— 再加线程只是白给服务端压力，
 *   拐点就在 8 附近（2026-11-28 用 `.verify/probe6/ThreadSweep.kt` 实测）。
 * - **每连接限速型**（网盘直链的常态）：实测本地 1 MiB/s/连接的服务端，
 *   1/2/4/8/16 线程分别跑出 0.98/1.95/3.90/7.82/15.63 MiB/s —— 严格线性，
 *   线程越多越快，直到撞上家宽上行或服务端风控。
 *
 * 同一平台在不同时段、不同节点也可能换策略，所以「用户设的线程数」只当上限，
 * 真实起点由这里的**历史实测**给出：达到历史峰值 95% 的最小线程数就是饱和点。
 */
internal object ThreadTuner {

    /** 判定「已经够快」的百分比：达到历史峰值的 95% 即认为饱和 */
    const val PEAK_PERCENT = 95L

    /** 每平台保留的实测样本上限（样本太多会把很久以前、换了网络环境的数据也算进来） */
    const val MAX_SAMPLES = 8

    /** 少于这么多档样本时不下结论：单档看不出拐点在哪 */
    const val MIN_SAMPLES = 2

    /** 线程数的合法区间（与设置项口径一致，见 `SettingsRepository.MAX_DOWNLOAD_THREADS`） */
    const val MIN_THREADS = 1
    const val MAX_THREADS = 512

    /** 一档实测结果：用 [threads] 路并发跑出的峰值吞吐 */
    data class Sample(val threads: Int, val bytesPerSec: Long)

    /**
     * 推出饱和线程数；样本不够或全都无效时返回 `null`（调用方回落到平台默认值）。
     *
     * 判定口径与实测工具一致：先找历史最高吞吐，再取「达到峰值 [PEAK_PERCENT]% 的最小线程数」。
     * 这样「1 线程就够快」的平台会得到 1，「必须 32 路才跑满」的平台会得到 32。
     */
    fun suggest(samples: List<Sample>): Int? {
        val valid = samples
            .filter { it.threads in MIN_THREADS..MAX_THREADS && it.bytesPerSec > 0L }
            .sortedBy { it.threads }
        if (valid.size < MIN_SAMPLES) return null
        val best = valid.maxOf { it.bytesPerSec }
        // 整数算阈值，避免浮点误差把边界样本漏掉
        val threshold = best * PEAK_PERCENT / 100L
        return valid.firstOrNull { it.bytesPerSec >= threshold }?.threads
    }

    /**
     * 还没学出结论时该用多少线程（探索档位）。
     *
     * 关键点：学习需要**两档以上**的实测才能比较快慢，而一旦有结论就会固定用学习值、
     * 再也不产生新样本 —— 那第一档从哪来？所以样本不足时不能一直用同一个默认值，
     * 要故意换一档跑：已有高档就往回收一半（省资源、看是不是本来就不需要那么多），
     * 只有低档就往上翻倍（看还能不能更快）。两次之后拐点就出来了。
     */
    fun explore(samples: List<Sample>, base: Int, ceiling: Int = MAX_THREADS): Int {
        val valid = samples.filter { it.threads in MIN_THREADS..MAX_THREADS && it.bytesPerSec > 0L }
        if (valid.isEmpty()) return base.coerceIn(MIN_THREADS, ceiling)
        if (valid.size >= MIN_SAMPLES) return (suggest(valid) ?: base).coerceIn(MIN_THREADS, ceiling)
        val seen = valid.first().threads
        val candidate = if (seen >= 8) seen / 2 else minOf(seen * 2, ceiling)
        return candidate.coerceIn(MIN_THREADS, ceiling)
    }

    /**
     * 把一档新的实测结果并进样本表：同一线程数只留最大值（同一档跑两次取好的那次），
     * 整体保持「最近写入的 [MAX_SAMPLES] 条」，按线程数升序输出。
     */
    fun merge(existing: List<Sample>, threads: Int, bytesPerSec: Long): List<Sample> {
        if (threads !in MIN_THREADS..MAX_THREADS || bytesPerSec <= 0L) return existing
        val ordered = LinkedHashMap<Int, Long>()
        existing.forEach { ordered[it.threads] = it.bytesPerSec }
        // 同线程：本次更快才覆盖（更慢说明这次网络更差，不该把历史好成绩冲掉）
        val previous = ordered[threads]
        if (previous == null || bytesPerSec > previous) {
            ordered.remove(threads)
            ordered[threads] = bytesPerSec
        } else {
            // 命中过就把它挪到队尾，代表「这个档位最近还测过」
            ordered.remove(threads)
            ordered[threads] = previous
        }
        val trimmed = ordered.entries.toList().takeLast(MAX_SAMPLES)
        return trimmed.map { Sample(it.key, it.value) }.sortedBy { it.threads }
    }

    /** 序列化成 prefs 里的一行：`16:7340032,32:8123456` */
    fun encode(samples: List<Sample>): String =
        samples.joinToString(",") { "${it.threads}:${it.bytesPerSec}" }

    /** 反序列化；脏数据（手改 prefs、旧版本格式）一律当没有，不抛异常 */
    fun decode(raw: String?): List<Sample> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { entry ->
                val parts = entry.split(':')
                if (parts.size != 2) return@mapNotNull null
                val threads = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
                val speed = parts[1].trim().toLongOrNull() ?: return@mapNotNull null
                if (threads !in MIN_THREADS..MAX_THREADS || speed <= 0L) null else Sample(threads, speed)
            }
            .sortedBy { it.threads }
    }
}
