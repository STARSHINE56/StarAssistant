package com.yunx.app.util

import java.net.URI

/** Redacts capability-bearing URL paths, queries, fragments and user info. */
object LogRedactor {
    private val absoluteUrl = Regex("""https?://[^\s\"'<>]+""", RegexOption.IGNORE_CASE)
    // 值前可带 Authorization 的认证方案（`Bearer xxx` / `Basic xxx`）：方案与凭证中间有空格，
    // 只匹配第一个词会只打码 `Bearer`、把真正的凭证留在导出日志里，所以方案与凭证一起打码。
    private val secretAssignment = Regex(
        """(?i)\b(cookie|authorization|access[_-]?token|refresh[_-]?token|captcha[_-]?token|app[_-]?token|token|password|passwd|pwd|device[_-]?sign|bduss|stoken|__puus|__pus|rmkey|signature|sign|secret[_-]?key)\b(\s*[=:]\s*)((?:(?:bearer|basic|token)\s+)?[^\s,;]+)"""
    )

    fun url(value: Any?): String {
        val raw = value?.toString()?.takeIf { it.isNotBlank() } ?: return "<none>"
        // P2P 快照本身包含 fgid/密钥/CDN 候选，长度可达数 KB；日志只保留协议名。
        if (raw.startsWith("baidu-p2p://", ignoreCase = true)) return "baidu-p2p://<redacted>"
        return runCatching {
            val uri = URI(raw)
            val scheme = uri.scheme?.lowercase() ?: return@runCatching "<relative-url>"
            val host = uri.host?.lowercase() ?: return@runCatching "<$scheme-url>"
            val defaultPort = (scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)
            val port = if (uri.port >= 0 && !defaultPort) ":${uri.port}" else ""
            "$scheme://$host$port"
        }.getOrDefault("<invalid-url>")
    }

    private val jsonSecret = Regex("""(?i)(["'](?:cookie|authorization|access[_-]?token|refresh[_-]?token|captcha[_-]?token|app[_-]?token|token|password|passwd|pwd|device[_-]?sign|bduss|stoken|__puus|__pus|rmkey|signature|sign|secret[_-]?key)["']\s*:\s*)"(?:\\.|[^"\\])*"""")
    private val authorizationScheme = Regex("""(?i)\b(authorization)(\s*[=:]\s*)((?:bearer|basic|token)\s+[^\s,;|]+)""")
    // `\s*` 也要放进负向前瞻：否则分隔符会回溯吐出空格，绕过 `(?!<redacted>)`，
    // 再把已打码的整段（含后续字段）一起吞掉。
    private val authHeader = Regex("""(?i)\b(cookie|authorization)(\s*[=:]\s*)(?!\s*<redacted>)(.*?)(?=\s+\w*token\s*=|\s+password\s*=|[|\r\n]|$)""")
    private val quotedSecretAssignment = Regex("""(?i)\b(cookie|authorization|access[_-]?token|refresh[_-]?token|captcha[_-]?token|app[_-]?token|token|password|passwd|pwd|device[_-]?sign|bduss|stoken|__puus|__pus|rmkey|signature|sign|secret[_-]?key)\b(\s*[=:]\s*)("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')""")
    fun line(value: String): String {
        val quoted = quotedSecretAssignment.replace(value) { it.groupValues[1] + it.groupValues[2] + "<redacted>" }
        val json = jsonSecret.replace(quoted) { it.groupValues[1] + "\"<redacted>\"" }
        val scheme = authorizationScheme.replace(json) { it.groupValues[1] + it.groupValues[2] + "<redacted>" }
        val headers = authHeader.replace(scheme) { it.groupValues[1] + it.groupValues[2] + "<redacted>" }
        val withoutUrls = absoluteUrl.replace(headers) { match -> url(match.value) }
        return secretAssignment.replace(withoutUrls) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}<redacted>"
        }
    }
}
