package com.yunx.app.data.update

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class GitHubMirrorManagerTest {

    @Before
    fun setUp() {
        GitHubMirrorManager.resetForTest()
    }

    @After
    fun tearDown() {
        GitHubMirrorManager.resetForTest()
    }

    @Test
    fun selectsFastestAvailableMirrorAndSkipsFailedOne() = runBlocking {
        val slowServer = MockWebServer()
        val fastServer = MockWebServer()
        val deadServer = MockWebServer()

        slowServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setHeadersDelay(180, TimeUnit.MILLISECONDS)
        }
        fastServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200)
        }
        deadServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(502)
        }

        slowServer.start()
        fastServer.start()
        deadServer.start()
        try {
            val mirrors = listOf(
                GitHubMirrorManager.MirrorNode("Dead", deadServer.url("/").toString()),
                GitHubMirrorManager.MirrorNode("Slow", slowServer.url("/").toString()),
                GitHubMirrorManager.MirrorNode("Fast", fastServer.url("/").toString())
            )
            val results = GitHubMirrorManager.selectBestMirror(
                forceRefresh = true,
                mirrors = mirrors,
                probeTarget = "probe.txt",
                client = OkHttpClient()
            )

            assertEquals(3, results.size)
            assertEquals("Fast", results.first().node.name)
            assertTrue(results.first().available)
            assertEquals(fastServer.url("/").toString(), GitHubMirrorManager.currentPrefix())
            assertFalse(results.last().available)
        } finally {
            slowServer.shutdown()
            fastServer.shutdown()
            deadServer.shutdown()
        }
    }

    @Test
    fun customPrefixOverridesAutoSelectionAndAvoidsDuplicatePrefixing() {
        val raw = "https://github.com/STARSHINE56/StarAssistant/releases/download/v1.2.6/app.apk"
        val custom = "https://my-mirror.example.com"
        val mirrored = GitHubMirrorManager.mirrorUrl(raw, customPrefix = custom)
        assertEquals("https://my-mirror.example.com/$raw", mirrored)

        // 重复调用不会二次拼接
        val onceMore = GitHubMirrorManager.mirrorUrl(mirrored, customPrefix = custom)
        assertEquals(mirrored, onceMore)
    }

    @Test
    fun failedMirrorCoolsDownAndRotatesToHealthyCandidate() {
        val now = 1_000_000L
        val first = GitHubMirrorManager.currentPrefix(nowMs = now)
        GitHubMirrorManager.markFailed(first, nowMs = now)
        val rotated = GitHubMirrorManager.currentPrefix(nowMs = now + 1000L)
        assertNotEquals(first, rotated)

        val candidates = GitHubMirrorManager.candidateUrls(
            "https://github.com/STARSHINE56/StarAssistant/releases/download/v1.2.6/app.apk",
            nowMs = now + 1000L
        )
        assertTrue(candidates.size >= 2)
        assertEquals(
            "https://github.com/STARSHINE56/StarAssistant/releases/download/v1.2.6/app.apk",
            candidates.last()
        )
    }
}
