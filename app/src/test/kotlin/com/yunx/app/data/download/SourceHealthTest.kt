package com.yunx.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 源健康降权的纯 JVM 测试：全部用显式 now 传时间，不依赖真实时钟。
 */
class SourceHealthTest {

    /** 单源永远返回 0（不参与降权，行为与改造前一致） */
    @Test
    fun singleSourceAlwaysPicksZero() {
        val health = SourceHealth(1)
        assertEquals(0, health.pick(0, now = 1_000L))
        health.onExpired(0, now = 1_000L)
        assertEquals(0, health.pick(0, now = 1_000L))
    }

    /** 健康状态下 pick 就返回槽位表指定的那条源 */
    @Test
    fun healthySourceIsPickedAsIs() {
        val health = SourceHealth(3)
        assertEquals(0, health.pick(0, now = 1_000L))
        assertEquals(1, health.pick(1, now = 1_000L))
        assertEquals(2, health.pick(2, now = 1_000L))
    }

    /** 直链过期 = 立即冷却，之后就跳过它 */
    @Test
    fun expiredSourceIsSkippedImmediately() {
        val health = SourceHealth(3, cooldownMs = 30_000L)
        health.onExpired(1, now = 1_000L)
        assertFalse(health.isAvailable(1, now = 1_000L))
        assertEquals(2, health.pick(1, now = 1_000L))
        // 冷却到期自动恢复，无需外部清理
        assertEquals(1, health.pick(1, now = 31_000L))
    }

    /** 普通失败要连攒两次才冷却 —— 一次网络抖动不该把好源摘掉 */
    @Test
    fun transientFailureNeedsTwoStrikes() {
        val health = SourceHealth(2, failureThreshold = 2, cooldownMs = 30_000L)
        health.onFailure(0, now = 1_000L)
        assertTrue(health.isAvailable(0, now = 1_000L))
        assertEquals(0, health.pick(0, now = 1_000L))
        health.onFailure(0, now = 1_100L)
        assertFalse(health.isAvailable(0, now = 1_100L))
        assertEquals(1, health.pick(0, now = 1_100L))
    }

    /** 成功一次就把失败计数清零：失败 → 成功 → 失败，不该冷却 */
    @Test
    fun successResetsFailureCount() {
        val health = SourceHealth(2, failureThreshold = 2, cooldownMs = 30_000L)
        health.onFailure(1, now = 1_000L)
        health.onSuccess(1)
        health.onFailure(1, now = 2_000L)
        assertTrue(health.isAvailable(1, now = 2_000L))
    }

    /** 全部源都在冷却：退化成「最早恢复的那条」，不能返回 -1 之类无源可用 */
    @Test
    fun allCoolingFallsBackToEarliest() {
        val health = SourceHealth(3, cooldownMs = 30_000L)
        health.onExpired(0, now = 1_000L)   // 恢复于 31_000
        health.onExpired(1, now = 5_000L)   // 恢复于 35_000
        health.onExpired(2, now = 9_000L)   // 恢复于 39_000
        assertEquals(0, health.pick(0, now = 10_000L))
        assertEquals(0, health.pick(2, now = 10_000L))
        // 源 0 先恢复：从别的源出发环形查找也会落到它身上
        assertEquals(0, health.pick(1, now = 31_500L))
    }

    /** 调试日志：能看出每条源是正常还是冷却中 */
    @Test
    fun describeReportsCooldown() {
        val health = SourceHealth(3, cooldownMs = 12_000L)
        health.onExpired(1, now = 1_000L)
        val text = health.describe(now = 1_000L)
        assertTrue(text.contains("#0 正常"))
        assertTrue(text.contains("#1 冷却12s"))
        assertTrue(text.contains("#2 正常"))
        assertEquals("#0 正常 #1 正常 #2 正常", health.describe(now = 13_000L))
    }

    /** 越界索引不能抛异常（任务重试时源数可能变小） */
    @Test
    fun outOfRangeIndexIsIgnored() {
        val health = SourceHealth(2)
        health.onSuccess(9)
        health.onFailure(-1, now = 1_000L)
        health.onExpired(7, now = 1_000L)
        assertTrue(health.isAvailable(0, now = 1_000L))
        assertFalse(health.isAvailable(9, now = 1_000L))
        // 越界起点被夹到有效范围：9 → 末位源 1，-1 → 首源 0
        assertEquals(1, health.pick(9, now = 1_000L))
        assertEquals(0, health.pick(-1, now = 1_000L))
    }
}
