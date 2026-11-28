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

package com.yunx.app.data.backup

import android.util.Log
import com.yunx.app.data.network.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 极简 WebDAV 客户端：只实现备份/恢复用到的那几个动作（PUT / GET / MKCOL / PROPFIND）。
 *
 * 为什么手写而不用三方 WebDAV 库：这里的需求就是「传一个文件、取一个文件」，
 * 而 OkHttp 早已在依赖里（更新检测、下载都在用），一百多行自己写比引库 + 跟版本划算。
 *
 * ★ 失败一律抛 [WebDavException]，message 直接面向用户 —— 若在这里把错误吞掉，
 *   UI 就分不清「密码错」「地址不通」「还没备份过」这几种情况了。
 */
class WebDavClient(
    private val baseUrl: String,
    private val user: String,
    private val password: String,
    /** 允许注入（单测换 MockWebServer）；默认复用全局 client，带诊断拦截器方便查日志 */
    private val client: OkHttpClient = defaultClient()
) {

    private val authHeader: String
        get() = Credentials.basic(user, password)

    /**
     * 拼完整 URL：base + 文件名，自动补 `/` 并逐段编码。
     *
     * ★ 空格必须编成 `%20` 而不是 `+`：URLEncoder 是给 query 用的，
     *   在 path 段里 `+` 表示字面加号，服务器会去找一个名字里真的带加号的文件。
     */
    private fun urlFor(fileName: String): String {
        val base = baseUrl.trimEnd('/')
        val name = fileName.trimStart('/')
            .split('/')
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "$base/$name"
    }

    /**
     * 上传（不存在则创建，存在则覆盖）。
     *
     * 用 PUT 而不是「先 DELETE 再 PUT」：WebDAV 的 PUT 本来就是这个语义，
     * 一次请求搞定，也避免了删成功、传失败时把上一份备份弄丢。
     */
    suspend fun upload(fileName: String, content: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(urlFor(fileName))
            .header("Authorization", authHeader)
            .put(content.toRequestBody(TEXT))
            .build()
        client.newCall(request).execute().use { response ->
            // 409 = 父目录不存在：部分服务器不允许 PUT 时隐式建目录，这里补建一次再重传
            if (response.code == 409) {
                mkcol(baseUrl.trimEnd('/'))
                val retry = Request.Builder()
                    .url(urlFor(fileName))
                    .header("Authorization", authHeader)
                    .put(content.toRequestBody(TEXT))
                    .build()
                client.newCall(retry).execute().use { again ->
                    if (!again.isSuccessful) {
                        throw WebDavException("上传失败：HTTP ${again.code}（目录可能不可写）")
                    }
                }
                return@withContext
            }
            if (!response.isSuccessful) {
                throw WebDavException("上传失败：HTTP ${response.code}")
            }
        }
    }

    /**
     * 取回文件内容；文件不存在（404）返回 null。
     *
     * 「还没备份过」是正常状态，不该让用户看到一条红色错误。
     */
    suspend fun download(fileName: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(urlFor(fileName))
            .header("Authorization", authHeader)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            when (response.code) {
                404 -> return@withContext null
                401, 403 -> throw WebDavException("认证失败：请检查 WebDAV 用户名与密码")
            }
            if (!response.isSuccessful) {
                throw WebDavException("下载失败：HTTP ${response.code}")
            }
            val text = response.body?.string()
            if (text.isNullOrEmpty()) {
                throw WebDavException("下载失败：服务器返回了空内容")
            }
            text
        }
    }

    /** 建目录；已存在时多数服务器回 405，直接当作成功（失败也只记日志，由后续 PUT 报真实原因） */
    private suspend fun mkcol(dirUrl: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(dirUrl.trimEnd('/') + "/")
            .header("Authorization", authHeader)
            .method("MKCOL", null)
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 405) {
                    Log.d(TAG, "MKCOL ${response.code}：$dirUrl")
                }
            }
        }.onFailure { Log.d(TAG, "MKCOL 异常：${it.message}") }
        Unit
    }

    /**
     * 连通性测试：保存配置前探一次目录，让用户当场知道地址/账号对不对。
     *
     * 少数服务器不开放 PROPFIND，此时 405 也当作可达（真正的写入错误会在备份时暴露）。
     */
    suspend fun testConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/")
                .header("Authorization", authHeader)
                .method("PROPFIND", null)
                .header("Depth", "0")
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    401, 403 -> throw WebDavException("认证失败：请检查用户名与密码")
                    404 -> throw WebDavException("路径不存在：HTTP 404，请检查地址末段目录")
                    405 -> Unit // 不支持 PROPFIND，但地址本身是通的
                    in 200..299 -> Unit
                    else -> throw WebDavException("无法访问：HTTP ${response.code}")
                }
            }
        }
    }

    private companion object {
        private const val TAG = "WebDavClient"

        /** 备份内容是 JSON（可能是密文 base64），按文本传即可，兼容性最好 */
        private val TEXT = "text/plain; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = HttpClients.apiClient()
            .newBuilder()
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

/** WebDAV 操作失败；message 直接面向用户展示 */
class WebDavException(message: String) : Exception(message)
