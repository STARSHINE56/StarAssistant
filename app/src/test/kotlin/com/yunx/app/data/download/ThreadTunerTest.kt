package com.yunx.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 线程数学习器的口径测试。
 *
 * 样本来自 2026-11-28 的两组实测（`.verify/probe6/ThreadSweep.kt`）：
 * 阿里云 CDN 直链（单连接饱和，拐点 8）与本地 1 MiB/s/连接限速服务（严格线性）。
 */
class ThreadTunerTest {

    private fun s(threads: Int, mib: Double) = ThreadTuner.Sample(threads, (mib * 1024 * 1024).toLong())

    /** 单连接已饱和型：8 路是拐点（1 路只有峰值的 91%，不够 95%） */
    @Test
    fun singleConnectionSaturatedPlatformPicksEight() {
        val samples = listOf(s(1, 15.89), s(8, 17.37), s(16, 16.84), s(32, 16.49))
        assertEquals(8, ThreadTuner.suggest(samples))
    }

    /** 每连接限速型：吞吐与线程数成正比，饱和点就在最高档 */
    @Test
    fun perConnectionThrottledPlatformPicksHighest() {
        val samples = listOf(s(1, 0.98), s(2, 1.95), s(4, 3.90), s(8, 7.82), s(16, 15.63))
        assertEquals(16, ThreadTuner.suggest(samples))
    }

    /** 各档一样快时不加线程：取最小达标档 */
    @Test
    fun flatThroughputPicksSmallestThreadCount() {
        val samples = listOf(s(1, 10.0), s(16, 10.1), s(32, 10.2))
        assertEquals(1, ThreadTuner.suggest(samples))
    }

    /** 只有一档样本看不出拐点，不下结论 */
    @Test
    fun singleSampleGivesNoAnswer() {
        assertNull(ThreadTuner.suggest(listOf(s(16, 10.0))))
        assertNull(ThreadTuner.suggest(emptyList()))
    }

    /** 非法线程数与 0 吞吐被过滤；过滤后不足两档也返回 null */
    @Test
    fun invalidSamplesAreIgnored() {
        val samples = listOf(
            ThreadTuner.Sample(0, 100),
            ThreadTuner.Sample(-1, 100),
            ThreadTuner.Sample(16, 0),
            ThreadTuner.Sample(9999, 100),
            s(8, 4.0),
        )
        assertNull(ThreadTuner.suggest(samples))
    }

    /** 同一线程数只留最快的那次，且新样本并入后答案跟着变 */
    @Test
    fun mergeKeepsFastestPerThreadAndUpdatesAnswer() {
        var samples = ThreadTuner.merge(emptyList(), 8, 4L * 1024 * 1024)
        samples = ThreadTuner.merge(samples, 8, 2L * 1024 * 1024) // 更慢的一次不该覆盖
        assertEquals(1, samples.size)
        assertEquals(4L * 1024 * 1024, samples[0].bytesPerSec)

        samples = ThreadTuner.merge(samples, 1, 1024L * 1024)
        assertEquals(listOf(1, 8), samples.map { it.threads })
        assertEquals(8, ThreadTuner.suggest(samples))
    }

    /** 样本表超过上限时丢最早写入的那档，并保持按线程数升序 */
    @Test
    fun mergeTrimsOldestSamples() {
        var samples = emptyList<ThreadTuner.Sample>()
        listOf(1, 2, 4, 8, 16, 32, 64, 128, 256).forEach { t ->
            samples = ThreadTuner.merge(samples, t, t * 1024L * 1024)
        }
        assertEquals(ThreadTuner.MAX_SAMPLES, samples.size)
        assertEquals(samples.sortedBy { it.threads }, samples)
        // 最早写入的 1 线程被挤掉了
        assertEquals(false, samples.any { it.threads == 1 })
    }

    /** prefs 里的落盘格式往返一致 */
    @Test
    fun encodeDecodeRoundTrip() {
        val samples = listOf(ThreadTuner.Sample(8, 7340032), ThreadTuner.Sample(32, 8123456))
        val raw = ThreadTuner.encode(samples)
        assertEquals("8:7340032,32:8123456", raw)
        assertEquals(samples, ThreadTuner.decode(raw))
    }

    /** 脏数据（手改 prefs、旧格式）当没有，不抛异常 */
    @Test
    fun decodeToleratesGarbage() {
        assertEquals(emptyList<ThreadTuner.Sample>(), ThreadTuner.decode(null))
        assertEquals(emptyList<ThreadTuner.Sample>(), ThreadTuner.decode("   "))
        assertEquals(emptyList<ThreadTuner.Sample>(), ThreadTuner.decode("abc,::,1:x,0:100,-4:100"))
        assertEquals(listOf(ThreadTuner.Sample(16, 100)), ThreadTuner.decode("16:100"))
    }

    /** 还没样本时用默认值起步（受上限约束） */
    @Test
    fun exploreStartsFromBase() {
        assertEquals(32, ThreadTuner.explore(emptyList(), 32))
        assertEquals(16, ThreadTuner.explore(emptyList(), 32, ceiling = 16))
    }

    /** 只有一档样本时要故意换一档跑，否则永远比不出拐点 */
    @Test
    fun exploreSwitchesToOtherGear() {
        // 已有高档：往回收一半，看是不是本来就不需要那么多
        assertEquals(16, ThreadTuner.explore(listOf(s(32, 10.0)), 32))
        // 只有低档：往上翻倍，看还能不能更快
        assertEquals(8, ThreadTuner.explore(listOf(s(4, 10.0)), 32))
        // 翻倍受上限约束（4 翻倍是 8，上限压到 6 就取 6）
        assertEquals(6, ThreadTuner.explore(listOf(s(4, 10.0)), 32, ceiling = 6))
    }

    /** 样本够两档后就不再来回试，直接用学到的结论（不再受 base 影响） */
    @Test
    fun exploreUsesLearnedValueOnceEnoughSamples() {
        val samples = listOf(s(16, 4.0), s(32, 4.1))
        assertEquals(16, ThreadTuner.explore(samples, base = 64))
    }
}
