package com.yunx.app.data.download

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFailurePolicyTest {

    @Test
    fun `死链与无权访问不再重试`() {
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("下载链接可能已失效 HTTP 404")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("下载链接可能已失效 HTTP 410")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("Range 请求被拒绝 HTTP 403")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("完整下载响应异常 HTTP 401")))
    }

    @Test
    fun `本地资源问题不再重试`() {
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("write failed: ENOSPC (No space left on device)")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("存储空间不足，请清理空间后继续下载")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("/sdcard/a.bin: EACCES (Permission denied)")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("未授予存储权限")))
    }

    @Test
    fun `文件内容变化不再重试`() {
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("文件大小发生变化，拒绝续传")))
        assertFalse(DownloadFailurePolicy.isRetryable(IOException("文件内容已发生变化，拒绝拼接旧分片")))
    }

    @Test
    fun `瞬时网络故障继续重试`() {
        assertTrue(DownloadFailurePolicy.isRetryable(SocketTimeoutException("timeout")))
        assertTrue(DownloadFailurePolicy.isRetryable(UnknownHostException("cdn.example.com")))
        assertTrue(DownloadFailurePolicy.isRetryable(IOException("unexpected end of stream")))
        assertTrue(DownloadFailurePolicy.isRetryable(IOException("connection reset by peer")))
        assertTrue(DownloadFailurePolicy.isRetryable(RuntimeException(IOException("EOF"))))
        // 没有任何消息的异常（例如自定义无参 IOException）按「值得再试」处理
        assertTrue(DownloadFailurePolicy.isRetryable(IOException()))
    }

    @Test
    fun `原因链里的状态码也能识别`() {
        val wrapped = IllegalStateException("保存失败", IOException("下载链接可能已失效 HTTP 404"))
        assertFalse(DownloadFailurePolicy.isRetryable(wrapped))
    }

    @Test
    fun `普通数字不会被误判成状态码`() {
        // 14010 里含 "401"、10401 里含 "401"，但前后都是数字，不算独立状态码
        assertTrue(DownloadFailurePolicy.isRetryable(IOException("fileSize=14010 上传输中断")))
        assertTrue(DownloadFailurePolicy.isRetryable(IOException("已写 10401 字节后断流")))
        assertTrue(DownloadFailurePolicy.isRetryable(IOException("attempt=4030 次后放弃")))
    }

    @Test
    fun `失败原因文案`() {
        assertEquals(
            "下载源已失效或文件已不存在",
            DownloadFailurePolicy.userMessage(IOException("下载链接可能已失效 HTTP 404"))
        )
        assertEquals(
            "文件内容已发生变化，为避免损坏已停止续传",
            DownloadFailurePolicy.userMessage(IOException("文件大小发生变化，拒绝续传"))
        )
        assertEquals(
            "网络连接异常，请检查网络后重试",
            DownloadFailurePolicy.userMessage(SocketTimeoutException("timeout"))
        )
        // 关键：这个异常不属于任何已知分类，也不含真正的 HTTP 状态码 —— 必须原样透出，
        // 绝不能因为消息里有 401 这三个数字就报「登录已失效」。
        assertEquals(
            "fileSize=14010 上传输中断",
            DownloadFailurePolicy.userMessage(IOException("fileSize=14010 上传输中断"))
        )
    }
}
