package com.yunx.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadStatsTest {
    @Test
    fun phaseDefaultsToEmptyAndCanBeCopied() {
        val initial = DownloadStats()
        assertEquals("", initial.phase)
        assertEquals("等待队列", initial.copy(phase = "等待队列").phase)
    }

    /** 单源是默认值：界面据此决定是否显示「N 源」 */
    @Test
    fun singleSourceIsDefault() {
        assertEquals(1, DownloadStats().sourceCount)
        assertEquals("", DownloadStats().sourceNote)
    }

    /**
     * 进度回调是最高频的更新点：它只能改速度/剩余时间/并发数，
     * 不能把多源标注冲掉（这条曾经是会踩的真 bug：新建对象就丢字段）。
     */
    @Test
    fun progressUpdateKeepsSourceInfo() {
        var stats = DownloadStats(
            sourceCount = 3,
            sourceNote = "#0 正常 #1 冷却12s #2 正常",
            phase = "下载中"
        )
        stats = stats.withProgress(speed = 2L * 1024 * 1024, remainMillis = 61_000L, chunkCount = 24)
        assertEquals(2L * 1024 * 1024, stats.speed)
        assertEquals(61_000L, stats.remainMillis)
        assertEquals(24, stats.chunkCount)
        assertEquals(3, stats.sourceCount)
        assertEquals("#0 正常 #1 冷却12s #2 正常", stats.sourceNote)
        assertEquals("下载中", stats.phase)
    }
}
