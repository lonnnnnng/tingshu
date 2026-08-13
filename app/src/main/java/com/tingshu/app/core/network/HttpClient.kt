package com.tingshu.app.core.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.FormBody
import java.util.concurrent.TimeUnit

/** 基于 OkHttp 的轻量 HTTP 客户端 */
object HttpClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .protocols(java.util.Arrays.asList(okhttp3.Protocol.HTTP_1_1))
        .build()

    /** 执行 GET 请求，返回 HTML 文本 */
    fun get(url: String, userAgent: String = DEFAULT_UA, referer: String = url): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent.ifBlank { DEFAULT_UA })
            .header("Referer", referer.ifBlank { url })
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.7")
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: return ""
            return decodeHtml(bytes, null)
        }
    }

    /** 执行 POST 请求（表单），返回 HTML 文本 */
    fun postForm(url: String, form: Map<String, String>, userAgent: String = DEFAULT_UA): String {
        val builder = FormBody.Builder()
        form.forEach { (k, v) -> builder.add(k, v) }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent.ifBlank { DEFAULT_UA })
            .header("Referer", url)
            .post(builder.build())
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: return ""
            return decodeHtml(bytes, null)
        }
    }

    /** 按字符集解码 HTML */
    private fun decodeHtml(bytes: ByteArray, charset: String?): String {
        return try {
            val cs = charset ?: detectCharset(bytes)
            String(bytes, java.nio.charset.Charset.forName(cs))
        } catch (e: Exception) {
            String(bytes, Charsets.UTF_8)
        }
    }

    /** 从 HTML 头检测字符集 */
    private fun detectCharset(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val m = Regex("""charset=["']?([\w-]+)""", RegexOption.IGNORE_CASE).find(head)
        return m?.groupValues?.get(1) ?: "UTF-8"
    }

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 10; SM-G981B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
}

class IOException(message: String) : Exception(message)
