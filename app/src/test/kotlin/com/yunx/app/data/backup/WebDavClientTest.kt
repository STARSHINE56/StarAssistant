package com.yunx.app.data.backup

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * WebDavClient 的行为测试：只覆盖备份/恢复真正会走到的分支。
 *
 * 用 MockWebServer 而不是真服务器：这里要断言的是「发出去的请求对不对」
 * （方法、路径编码、Basic 认证头、409 后是否补 MKCOL），真服务器只能看到结果看不到过程。
 */
class WebDavClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun newClient(): WebDavClient = WebDavClient(
        baseUrl = server.url("/dav").toString(),
        user = "user",
        password = "pass"
    )

    /** 文件名里的空格必须编成 %20（URLEncoder 默认给的是 +，在 path 段里是错的） */
    @Test
    fun uploadSendsPutWithBasicAuthAndEncodedName() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))

        newClient().upload("yunx backup.json", """{"a":1}""")

        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/dav/yunx%20backup.json", request.path)
        assertEquals("Basic dXNlcjpwYXNz", request.getHeader("Authorization"))
        assertEquals("""{"a":1}""", request.body.readUtf8())
    }

    /** 409 = 父目录不存在：先 MKCOL 再重传一次 */
    @Test
    fun uploadRetriesAfterMkcolOnConflict() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(409))
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(MockResponse().setResponseCode(201))

        newClient().upload("a.json", "{}")

        assertEquals("PUT", server.takeRequest().method)
        assertEquals("MKCOL", server.takeRequest().method)
        val retry = server.takeRequest()
        assertEquals("PUT", retry.method)
        assertEquals("/dav/a.json", retry.path)
    }

    /** 上传失败要带上状态码，UI 才能让用户分清「目录不可写」还是「没连上」 */
    @Test
    fun uploadThrowsOnFailureStatus() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(507))

        val error = runCatching { newClient().upload("a.json", "{}") }.exceptionOrNull()

        assertTrue(error is WebDavException)
        assertTrue(error!!.message!!.contains("507"))
    }

    @Test
    fun downloadReturnsBody() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"version":2}""")
        )

        assertEquals("""{"version":2}""", newClient().download("a.json"))
    }

    /** 「还没备份过」是正常状态，不能抛异常 */
    @Test
    fun downloadReturnsNullWhenMissing() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        assertNull(newClient().download("a.json"))
    }

    /** 空响应体也算失败（服务器 200 但什么都没给，继续导入只会得到一句莫名其妙的解析错误） */
    @Test
    fun downloadFailsOnEmptyBody() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val error = runCatching { newClient().download("a.json") }.exceptionOrNull()

        assertTrue(error is WebDavException)
    }

    @Test
    fun downloadFailsOnAuthError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))

        val error = runCatching { newClient().download("a.json") }.exceptionOrNull()

        assertTrue(error is WebDavException)
        assertTrue(error!!.message!!.contains("认证失败"))
    }

    @Test
    fun testConnectionSucceedsOnMultiStatus() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207))

        val result = newClient().testConnection()

        assertTrue(result.isSuccess)
        assertEquals("PROPFIND", server.takeRequest().method)
    }

    /** 少数服务器不开放 PROPFIND：405 也当作「地址可达」 */
    @Test
    fun testConnectionAcceptsMethodNotAllowed() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(405))

        assertTrue(newClient().testConnection().isSuccess)
    }

    @Test
    fun testConnectionFailsOnBadCredentials() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))

        assertTrue(newClient().testConnection().isFailure)
    }

    @Test
    fun testConnectionReportsMissingPath() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        val result = newClient().testConnection()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("路径不存在"))
    }
}
