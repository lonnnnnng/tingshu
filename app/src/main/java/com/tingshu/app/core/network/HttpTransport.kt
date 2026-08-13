package com.tingshu.app.core.network

import com.tingshu.app.data.source.NetworkSpec
import com.tingshu.app.data.source.RequestMethod
import com.tingshu.app.data.source.RequestSpec
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

data class HttpResponse(
    val status: Int,
    val headers: Map<String, String>,
    val body: String,
    val finalUrl: String,
)

fun interface HttpTransport {
    suspend fun execute(request: RequestSpec, network: NetworkSpec, referer: String): HttpResponse
}

/**
 * V2 请求保留状态码、响应头和最终 URL，解析错误才能明确区分网络失败与页面结构变化。
 *
 * @author long
 */
class OkHttpTransport : HttpTransport {
    override suspend fun execute(request: RequestSpec, network: NetworkSpec, referer: String): HttpResponse {
        val client = OkHttpClient.Builder()
            .connectTimeout(network.timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(network.timeoutMs, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .build()
        val builder = Request.Builder().url(request.url)
        network.headers.forEach(builder::header)
        request.headers.forEach(builder::header)
        builder.header("User-Agent", network.userAgent.ifBlank { DEFAULT_USER_AGENT })
        if (referer.isNotBlank()) builder.header("Referer", referer)
        when (request.method) {
            RequestMethod.GET -> builder.get()
            RequestMethod.POST_FORM -> {
                val form = FormBody.Builder(Charset.forName(request.charset)).apply {
                    request.form.forEach(::add)
                }.build()
                builder.post(form)
            }
        }
        client.newCall(builder.build()).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            val charset = response.body?.contentType()?.charset(Charset.forName(request.charset))
                ?: Charset.forName(request.charset)
            val body = String(bytes, charset)
            if (!response.isSuccessful) throw TransportException(response.code, request.url)
            return HttpResponse(
                status = response.code,
                headers = response.headers.toMultimap().mapValues { it.value.joinToString(",") },
                body = body,
                finalUrl = response.request.url.toString(),
            )
        }
    }

    private companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36"
    }
}

class TransportException(val status: Int, url: String) : Exception("HTTP $status: $url")
