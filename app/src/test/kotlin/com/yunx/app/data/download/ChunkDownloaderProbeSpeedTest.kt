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

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 多源测速：只验证"读一小段就断开、失败就返回 null"这一层，不碰真实网络。 */
class ChunkDownloaderProbeSpeedTest {

    private lateinit var server: MockWebServer
    private val downloader by lazy { ChunkDownloader { OkHttpClient() } }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `正常响应返回正吞吐且只请求约定字节数`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setBody(Buffer().write(ByteArray(32 * 1024) { 7 }))
        )
        val speed = downloader.probeSpeed(
            server.url("/speed.bin").toString(),
            emptyMap(),
            sampleBytes = 32L * 1024,
            timeoutMs = 5_000
        )
        assertNotNull("应测出吞吐", speed)
        assertTrue("吞吐应为正数，实际=$speed", speed!! > 0)
        val recorded = server.takeRequest()
        assertEquals("bytes=0-32767", recorded.getHeader("Range"))
        assertEquals("identity", recorded.getHeader("Accept-Encoding"))
    }

    @Test
    fun `调用方自带的 Range 头会被测速请求覆盖`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setBody(Buffer().write(ByteArray(8 * 1024)))
        )
        downloader.probeSpeed(
            server.url("/speed.bin").toString(),
            mapOf("Range" to "bytes=100-200", "Cookie" to "k=v"),
            sampleBytes = 4L * 1024,
            timeoutMs = 5_000
        )
        val recorded = server.takeRequest()
        assertEquals("bytes=0-4095", recorded.getHeader("Range"))
        // 其他业务请求头（鉴权/Cookie）必须照旧带上，否则限速节点会直接 403
        assertEquals("k=v", recorded.getHeader("Cookie"))
    }

    @Test
    fun `非成功状态码返回 null`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))
        val speed = downloader.probeSpeed(
            server.url("/missing.bin").toString(),
            emptyMap(),
            timeoutMs = 5_000
        )
        assertNull("404 应视为测速失败", speed)
    }

    @Test
    fun `超时返回 null 且不抛异常`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val speed = downloader.probeSpeed(
            server.url("/slow.bin").toString(),
            emptyMap(),
            timeoutMs = 600
        )
        assertNull("超时应静默降级", speed)
    }
}
