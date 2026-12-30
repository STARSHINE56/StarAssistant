package com.yunx.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 聚合网盘资源搜索客户端（兼容 PanSou 等开源网盘搜索 API）。
 *
 * 用户可在设置中配置自建或常用搜索 API 地址，实现「搜资源 → 自动带提取码填入解析 → 高速下载」闭环。
 */
object PanSearchClient {

    data class SearchItem(
        val title: String,
        val url: String,
        val password: String = "",
        val cloudType: String = "",
        val datetime: String = "",
        val source: String = ""
    ) {
        /** 拼出可直接粘贴给解析页的文本（含提取码） */
        fun toResolvableText(): String =
            if (password.isNotBlank()) "$url 提取码：$password" else url
    }

    suspend fun search(
        endpoint: String,
        keyword: String,
        cloudType: String = ""
    ): Result<List<SearchItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = endpoint.trim().trimEnd('/')
            if (base.isBlank()) {
                throw IllegalStateException("请先配置网盘搜索 API 地址（兼容 PanSou 接口）")
            }
            val kw = keyword.trim()
            if (kw.isBlank()) return@runCatching emptyList()

            val encodedKw = URLEncoder.encode(kw, "UTF-8")
            val apiUrl = if (base.contains("{kw}")) {
                base.replace("{kw}", encodedKw)
            } else {
                val path = if (base.endsWith("/api/search")) base else "$base/api/search"
                buildString {
                    append("$path?kw=$encodedKw")
                    if (cloudType.isNotBlank()) {
                        append("&cloud_types=${URLEncoder.encode(cloudType, "UTF-8")}")
                    }
                }
            }

            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "StarAssistant/1.2.7")
                .build()

            val body = HttpClients.apiClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("搜索接口返回 HTTP ${resp.code}")
                }
                resp.body?.string().orEmpty()
            }
            parseResponse(body)
        }
    }

    internal fun parseResponse(jsonText: String): List<SearchItem> {
        val root = JSONObject(jsonText)
        val data = root.optJSONObject("data") ?: root
        val results = ArrayList<SearchItem>()

        // 1. PanSou 标准格式：data.merged_by_type = { "quark": [...], "baidu": [...] }
        val merged = data.optJSONObject("merged_by_type")
        if (merged != null) {
            val keys = merged.keys()
            while (keys.hasNext()) {
                val type = keys.next()
                val arr = merged.optJSONArray(type) ?: continue
                collectArray(arr, type, results)
            }
        }

        // 2. 兼容平铺格式：data.results / results / list
        if (results.isEmpty()) {
            val arr = data.optJSONArray("results")
                ?: data.optJSONArray("list")
                ?: root.optJSONArray("results")
            if (arr != null) {
                collectArray(arr, "", results)
            }
        }

        return results.distinctBy { it.url }
    }

    private fun collectArray(arr: JSONArray, fallbackType: String, out: MutableList<SearchItem>) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.optString("url").ifBlank { obj.optString("link") }.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("magnet:")) continue
            val title = obj.optString("note")
                .ifBlank { obj.optString("title") }
                .ifBlank { obj.optString("name") }
                .trim()
                .ifBlank { url }
            val pwd = obj.optString("password")
                .ifBlank { obj.optString("pwd") }
                .ifBlank { obj.optString("code") }
                .trim()
            val cloudType = obj.optString("type").ifBlank { fallbackType }.trim()
            val datetime = obj.optString("datetime").ifBlank { obj.optString("time") }.trim()
            val source = obj.optString("source").trim()
            out.add(
                SearchItem(
                    title = title,
                    url = url,
                    password = pwd,
                    cloudType = cloudType,
                    datetime = datetime,
                    source = source
                )
            )
        }
    }
}
