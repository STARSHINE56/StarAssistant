package com.yunx.app.data.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 轻量级内置 DNS-over-HTTPS (DoH) 解析器。
 *
 * 采用 RFC 8484 JSON 端点（阿里 DoH / 腾讯 DNSPod / Cloudflare / 自定义端点），
 * 零额外第三方依赖；带内存 TTL 缓存并在 DoH 不可达时自动回退系统 DNS，保证下载与解析永不中断。
 */
class DohDns(
    private val endpointUrl: String,
    private val bootstrapClient: OkHttpClient = defaultBootstrapClient()
) : Dns {

    private data class CacheEntry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    override fun lookup(hostname: String): List<InetAddress> {
        val cleanHost = hostname.trim().lowercase()
        if (cleanHost.isEmpty()) return Dns.SYSTEM.lookup(hostname)
        // 避免 DoH 端点自身域名死循环解析
        val endpointHost = endpointUrl.toHttpUrlOrNull()?.host?.lowercase()
        if (endpointHost != null && cleanHost == endpointHost) {
            return Dns.SYSTEM.lookup(hostname)
        }
        // 纯 IP 直接走系统解析
        if (isIpLiteral(cleanHost)) return Dns.SYSTEM.lookup(hostname)

        val now = System.currentTimeMillis()
        cache[cleanHost]?.let { entry ->
            if (entry.expiresAtMs > now && entry.addresses.isNotEmpty()) {
                return entry.addresses
            }
        }

        val resolved = runCatching { queryDohJson(cleanHost) }.getOrNull()
        if (resolved != null && resolved.first.isNotEmpty()) {
            cache[cleanHost] = CacheEntry(resolved.first, now + resolved.second * 1000L)
            return resolved.first
        }
        return Dns.SYSTEM.lookup(hostname)
    }

    internal fun queryDohJson(hostname: String): Pair<List<InetAddress>, Long>? {
        val base = endpointUrl.toHttpUrlOrNull() ?: return null
        val url = base.newBuilder()
            .addQueryParameter("name", hostname)
            .addQueryParameter("type", "A")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-json")
            .build()
        bootstrapClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            return parseDohJsonResponse(body)
        }
    }

    companion object {
        const val MODE_OFF = "off"
        const val MODE_ALIDNS = "alidns"
        const val MODE_DNSPOD = "dnspod"
        const val MODE_CLOUDFLARE = "cloudflare"
        const val MODE_CUSTOM = "custom"

        const val URL_ALIDNS = "https://dns.alidns.com/resolve"
        const val URL_DNSPOD = "https://doh.pub/resolve"
        const val URL_CLOUDFLARE = "https://cloudflare-dns.com/dns-query"

        fun resolveEndpoint(mode: String, customUrl: String?): String? = when (mode) {
            MODE_ALIDNS -> URL_ALIDNS
            MODE_DNSPOD -> URL_DNSPOD
            MODE_CLOUDFLARE -> URL_CLOUDFLARE
            MODE_CUSTOM -> customUrl?.trim()?.takeIf { it.startsWith("https://") }
            else -> null
        }

        fun modeLabel(mode: String): String = when (mode) {
            MODE_ALIDNS -> "阿里 DoH"
            MODE_DNSPOD -> "腾讯 DNSPod DoH"
            MODE_CLOUDFLARE -> "Cloudflare DoH"
            MODE_CUSTOM -> "自定义 DoH"
            else -> "系统默认 DNS"
        }

        internal fun parseDohJsonResponse(json: String): Pair<List<InetAddress>, Long>? {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            if (root.optInt("Status", -1) != 0) return null
            val answers = root.optJSONArray("Answer") ?: return null
            val addrs = ArrayList<InetAddress>()
            var minTtl = 300L
            for (i in 0 until answers.length()) {
                val ans = answers.optJSONObject(i) ?: continue
                val type = ans.optInt("type", -1)
                if (type != 1 && type != 28) continue
                val data = ans.optString("data", "").trim()
                if (data.isBlank()) continue
                val ttl = ans.optLong("TTL", 300L).coerceIn(30L, 3600L)
                if (ttl < minTtl) minTtl = ttl
                runCatching { InetAddress.getByName(data) }.getOrNull()?.let(addrs::add)
            }
            if (addrs.isEmpty()) return null
            return addrs to minTtl
        }

        internal fun isIpLiteral(host: String): Boolean {
            if (host.contains(':')) return true
            return host.all { it in '0'..'9' || it == '.' }
        }

        private fun defaultBootstrapClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }
}
