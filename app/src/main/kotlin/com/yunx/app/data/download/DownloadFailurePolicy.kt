package com.yunx.app.data.download

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 下载失败分类：只负责把底层异常转换成用户可理解的中文原因，
 * 不改变权限、认证或来源校验逻辑。
 */
object DownloadFailurePolicy {

    fun isNetworkFailure(error: Throwable): Boolean {
        val chain = generateSequence(error as Throwable?) { it.cause }
        return chain.any {
            it is UnknownHostException ||
                it is SocketTimeoutException ||
                it is IOException && (
                    it.message.orEmpty().contains("failed to connect", ignoreCase = true) ||
                    it.message.orEmpty().contains("connection reset", ignoreCase = true) ||
                    it.message.orEmpty().contains("network is unreachable", ignoreCase = true) ||
                    it.message.orEmpty().contains("software caused connection abort", ignoreCase = true)
                )
        }
    }

    /**
     * 这次失败还值不值得自动重试。
     *
     * 自动重试只对「换条连接就可能好」的瞬时故障有意义。下面这几类重试一万次也没用：
     * - 直链失效 / 无权访问（401、403）与文件已删除（404、410）：刷新直链的机会在
     *   [com.yunx.app.data.download.DownloadSourceRefresh] 那条路上已经用过了，同一个死链
     *   再试三次只是让任务原地空转；
     * - 本地空间不足（ENOSPC）与存储权限缺失（EACCES）：资源不恢复，重试必败，
     *   而且每轮重试都会再走一遍保存流程（半成品删了又建，空间只减不增）；
     * - 文件内容已变化：重试会拿旧分片拼出新文件，属于数据损坏风险，必须让用户决定。
     *
     * 其余（网络抖动、超时、5xx、Range 被拒、未知异常）一律继续重试 —— 这类换连接确实常能立刻恢复。
     */
    fun isRetryable(error: Throwable): Boolean {
        val chain = generateSequence(error as Throwable?) { it.cause }
        val messages = chain.mapNotNull { it.message }.toList()
        val raw = messages.joinToString(" | ")
        return when {
            raw.isBlank() -> true
            raw.contains("No space left", ignoreCase = true) ||
                raw.contains("ENOSPC", ignoreCase = true) ||
                raw.contains("空间不足") -> false

            raw.contains("permission", ignoreCase = true) ||
                raw.contains("EACCES", ignoreCase = true) ||
                raw.contains("未授予存储权限") -> false

            // 注意别写成「文件大小变化」：真实异常消息是「文件大小发生变化」，中间多了两个字
            raw.contains("文件") && raw.contains("变化") -> false
            raw.contains("文件大小校验失败") -> false

            // HTTP 状态类：只认明确的「链接/权限没了」，别把 4010 之类的普通数字误伤成 401
            hasHttpStatus(raw, 401) || hasHttpStatus(raw, 403) ||
                hasHttpStatus(raw, 404) || hasHttpStatus(raw, 410) -> false

            else -> true
        }
    }

    /** 消息里是否出现了独立的 HTTP 状态码（前后不接其他数字，避免把 fileSize 之类误判成状态码） */
    private fun hasHttpStatus(raw: String, code: Int): Boolean {
        var index = raw.indexOf(code.toString())
        while (index >= 0) {
            val before = raw.getOrNull(index - 1)
            val after = raw.getOrNull(index + 3)
            val beforeOk = before == null || !before.isDigit()
            val afterOk = after == null || !after.isDigit()
            if (beforeOk && afterOk) return true
            index = raw.indexOf(code.toString(), index + 1)
        }
        return false
    }

    fun userMessage(error: Throwable): String {
        val raw = generateSequence(error as Throwable?) { it.cause }
            .mapNotNull { it.message }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        return when {
            raw.contains("No space left", ignoreCase = true) ||
                raw.contains("ENOSPC", ignoreCase = true) ||
                raw.contains("空间不足") ->
                "存储空间不足，请清理空间后继续下载"

            raw.contains("permission", ignoreCase = true) ||
                raw.contains("EACCES", ignoreCase = true) ||
                raw.contains("未授予存储权限") ->
                "没有保存文件所需的存储权限"

            // 用 hasHttpStatus 而不是裸 contains("401")：「fileSize=14010」这种消息里也含 401，
            // 裸匹配会把普通的 IO 异常误报成「登录失效」，用户照着提示去重新登录也没用。
            hasHttpStatus(raw, 401) ->
                "登录状态或下载授权已失效，请重新登录后重试"

            hasHttpStatus(raw, 403) ->
                "下载链接已失效或当前账号无权访问，请重新获取链接"

            hasHttpStatus(raw, 404) || hasHttpStatus(raw, 410) ->
                "下载源已失效或文件已不存在"

            (raw.contains("文件") && raw.contains("变化")) ||
                raw.contains("文件大小校验失败") ->
                "文件内容已发生变化，为避免损坏已停止续传"

            raw.contains("Range", ignoreCase = true) ->
                "服务器暂不支持当前断点下载方式，已尝试兼容处理"

            isNetworkFailure(error) ->
                "网络连接异常，请检查网络后重试"

            raw.isNotBlank() -> raw
            else -> "下载失败，请稍后重试"
        }
    }
}
