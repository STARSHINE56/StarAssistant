package com.yunx.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 自定义解析器扩展引擎（兼容 NFD 协议与用户自定义 JSON 规则）。
 *
 * 1. 内置识别小飞机盘、城通网盘、文叔叔、永硕E盘、天翼云盘、飞书云盘、WPS 云文档、Cloudreve 等扩展网盘；
 * 2. 支持用户导入/编辑自定义 JSON 解析规则，无需发版更新 APK 即可扩展新站点；
 * 3. 可配置 NFD 兼容直链解析服务地址（自动携带 Referer 与可选提取码）。
 */
object CustomParserEngine {

    data class CustomRule(
        val id: String,
        val name: String,
        val urlPattern: String,
        val apiTemplate: String,
        val directUrlJsonPath: String = "data.downLink",
        val fileNameJsonPath: String = "data.fileName",
        val referer: String = "",
        val enabled: Boolean = true
    )

    data class ExtendedMatch(
        val driveName: String,
        val url: String,
        val passcode: String,
        val matchedRule: CustomRule? = null
    )

    data class ResolvedResult(
        val driveName: String,
        val fileName: String,
        val downloadUrl: String,
        val size: Long = -1L,
        val headers: Map<String, String> = emptyMap()
    )

    private val URL_EXTRACT = Regex("""https?://[^\s"'<>]+""")
    private val PWD_EXTRACT = Regex("""(?:提取码|密码|访问码|pwd|code)[：:\s=]*([A-Za-z0-9]{3,8})""", RegexOption.IGNORE_CASE)

    /** 内置扩展网盘识别表（除原生 10 大网盘之外的常见分享站） */
    private val builtinExtendedDrives: List<Pair<String, Regex>> = listOf(
        "小飞机网盘" to Regex("""(?:share\.feijipan\.com|feijix\.com)/s/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE),
        "城通网盘" to Regex("""(?:url\d*\.ctfile\.com|ctfile\.com|474b\.com|72k\.us)/(?:f|d|file)/[A-Za-z0-9_\-]+""", RegexOption.IGNORE_CASE),
        "文叔叔" to Regex("""(?:wenshushu\.cn|ws28\.cn)/f/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE),
        "永硕E盘" to Regex("""[A-Za-z0-9\-]+\.ysepan\.com""", RegexOption.IGNORE_CASE),
        "天翼云盘" to Regex("""cloud\.189\.cn/(?:t/|web/share\?code=)[A-Za-z0-9]+""", RegexOption.IGNORE_CASE),
        "飞书云盘" to Regex("""[A-Za-z0-9\-]+\.(?:feishu\.cn|larksuite\.com)/(?:file|drive|docs|docx)/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE),
        "WPS云文档" to Regex("""(?:www\.)?kdocs\.cn/l/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE),
        "Cloudreve" to Regex("""https?://[^\s/]+/s/[A-Za-z0-9]{6,16}(?:[?#][^\s]*)?$""", RegexOption.IGNORE_CASE)
    )

    fun parseRules(json: String?): List<CustomRule> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { "rule_$i" }
                    val name = o.optString("name").trim()
                    val pattern = o.optString("urlPattern").trim()
                    val api = o.optString("apiTemplate").trim()
                    if (name.isBlank() || pattern.isBlank() || api.isBlank()) continue
                    add(
                        CustomRule(
                            id = id,
                            name = name,
                            urlPattern = pattern,
                            apiTemplate = api,
                            directUrlJsonPath = o.optString("directUrlJsonPath", "data.downLink"),
                            fileNameJsonPath = o.optString("fileNameJsonPath", "data.fileName"),
                            referer = o.optString("referer", ""),
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeRules(rules: List<CustomRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("urlPattern", r.urlPattern)
                    put("apiTemplate", r.apiTemplate)
                    put("directUrlJsonPath", r.directUrlJsonPath)
                    put("fileNameJsonPath", r.fileNameJsonPath)
                    put("referer", r.referer)
                    put("enabled", r.enabled)
                }
            )
        }
        return arr.toString(2)
    }

    /** 识别文本是否命中用户自定义规则或内置扩展网盘 */
    fun match(text: String, customRules: List<CustomRule> = emptyList()): ExtendedMatch? {
        val url = URL_EXTRACT.find(text.trim())?.value?.trimEnd(')', ']', '>', '，', '。', ',', ';') ?: return null
        val passcode = PWD_EXTRACT.find(text)?.groupValues?.getOrNull(1).orEmpty()

        for (rule in customRules) {
            if (!rule.enabled) continue
            val regex = runCatching { Regex(rule.urlPattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: continue
            if (regex.containsMatchIn(url)) {
                return ExtendedMatch(rule.name, url, passcode, rule)
            }
        }
        for ((name, regex) in builtinExtendedDrives) {
            if (regex.containsMatchIn(url)) {
                return ExtendedMatch(name, url, passcode, null)
            }
        }
        return null
    }

    /** 执行自定义规则或 NFD 兼容接口解析 */
    suspend fun resolve(
        match: ExtendedMatch,
        nfdEndpoint: String
    ): Result<ResolvedResult> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedUrl = URLEncoder.encode(match.url, "UTF-8")
            val encodedPwd = URLEncoder.encode(match.passcode, "UTF-8")
            val rule = match.matchedRule

            val requestUrl = if (rule != null) {
                rule.apiTemplate
                    .replace("{url}", encodedUrl)
                    .replace("{pwd}", encodedPwd)
            } else {
                val base = nfdEndpoint.trim().trimEnd('/')
                if (base.isBlank()) {
                    throw IllegalStateException("已识别为「${match.driveName}」，请先在「设置 → 扩展解析器」配置 NFD 解析服务地址或导入自定义规则")
                }
                buildString {
                    append("$base/json/parser?url=$encodedUrl")
                    if (match.passcode.isNotBlank()) append("&pwd=$encodedPwd")
                }
            }

            val req = Request.Builder()
                .url(requestUrl)
                .header("Referer", "com.xingchen.assistant")
                .header("User-Agent", "StarAssistant/1.2.7")
                .build()

            val body = HttpClients.apiClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("扩展解析服务返回 HTTP ${resp.code}")
                }
                resp.body?.string().orEmpty()
            }

            val json = JSONObject(body)
            val directUrl = if (rule != null) {
                extractJsonPath(json, rule.directUrlJsonPath)
            } else {
                extractJsonPath(json, "data.downLink")
                    .ifBlank { extractJsonPath(json, "data") }
                    .ifBlank { extractJsonPath(json, "url") }
            }
            if (!directUrl.startsWith("http://") && !directUrl.startsWith("https://")) {
                val msg = json.optString("msg").ifBlank { json.optString("message") }
                throw IllegalStateException(msg.ifBlank { "扩展解析未返回有效直链" })
            }
            val fileName = if (rule != null) {
                extractJsonPath(json, rule.fileNameJsonPath)
            } else {
                extractJsonPath(json, "data.fileName")
                    .ifBlank { extractJsonPath(json, "fileName") }
            }.ifBlank {
                directUrl.substringBefore('?').substringAfterLast('/').ifBlank { "${match.driveName}_文件" }
            }
            val headers = buildMap {
                val ref = rule?.referer.orEmpty()
                if (ref.isNotBlank()) put("Referer", ref)
            }
            ResolvedResult(
                driveName = match.driveName,
                fileName = fileName,
                downloadUrl = directUrl,
                headers = headers
            )
        }
    }

    internal fun extractJsonPath(root: JSONObject, path: String): String {
        if (path.isBlank()) return ""
        val parts = path.split('.')
        var current: Any? = root
        for (part in parts) {
            current = when (current) {
                is JSONObject -> current.opt(part)
                else -> return ""
            }
        }
        return when (current) {
            is String -> current.trim()
            is Number, is Boolean -> current.toString()
            else -> ""
        }
    }
}
