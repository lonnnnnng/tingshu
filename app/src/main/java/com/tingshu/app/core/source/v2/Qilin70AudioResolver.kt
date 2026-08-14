package com.tingshu.app.core.source.v2

import com.tingshu.app.core.network.HttpTransport
import com.tingshu.app.core.source.AudioResolutionException
import com.tingshu.app.data.model.ResolvedAudio
import com.tingshu.app.data.source.RequestSpec
import com.tingshu.app.data.source.SourceDefinition
import java.net.URI
import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 70ts 的站点特化边界只覆盖章节 iframe 和 jPlayer 表达式；搜索、详情和目录仍由 JSON 驱动。
 *
 * @author long
 */
class Qilin70AudioResolver(private val transport: HttpTransport) {
    suspend fun resolve(episodeUrl: String, source: SourceDefinition): ResolvedAudio {
        val chapter = transport.execute(RequestSpec(url = episodeUrl), source.network, episodeUrl)
        parseEmbeddedMediaUrl(chapter.body)?.let { return resolved(it, episodeUrl, source) }
        val iframe = org.jsoup.Jsoup.parse(chapter.body, chapter.finalUrl).selectFirst("iframe#play[src]")
            ?.attr("src").orEmpty()
        if (iframe.isBlank()) throw AudioResolutionException("70ts 章节页未找到 iframe#play")
        val playerUrl = SourceEngine.resolveUrl(chapter.finalUrl, iframe)
        val player = transport.execute(RequestSpec(url = playerUrl), source.network, episodeUrl)
        val mediaUrl = parseEmbeddedMediaUrl(player.body)
            ?: throw AudioResolutionException("70ts 播放器未返回 jPlayer 媒体地址")
        return resolved(mediaUrl, episodeUrl, source)
    }

    private fun resolved(url: String, episodeUrl: String, source: SourceDefinition): ResolvedAudio {
        return ResolvedAudio(
            url = encodeNonAsciiPath(url),
            headers = buildMap {
                put("Referer", episodeUrl)
                source.network.userAgent.takeIf(String::isNotBlank)?.let { put("User-Agent", it) }
            },
        )
    }

    companion object {
        internal fun parseEmbeddedMediaUrl(html: String): String? {
            val normalized = html.replace("\\/", "/")
            val variables = Regex("""(?:var\s+)?((?:m?url)\d+)\s*=\s*['\"]([^'\"]*)['\"]""", RegexOption.IGNORE_CASE)
                .findAll(normalized)
                .associate { it.groupValues[1] to it.groupValues[2] }
            val expression = Regex(
                """(?:mp3|m4a|oga|aac)\s*:\s*['\"]([^'\"]*)['\"]\s*\+\s*((?:m?url)\d+)\s*\+\s*['\"]([^'\"]*)['\"]""",
                RegexOption.IGNORE_CASE,
            ).find(normalized)
            if (expression != null) {
                val prefix = expression.groupValues[1]
                val variable = variables[expression.groupValues[2]].orEmpty()
                val suffix = expression.groupValues[3]
                (prefix + variable + suffix).takeIf { it.startsWith("http") }?.let { return unescape(it) }
            }
            val reverseExpression = Regex(
                """(?:mp3|m4a|oga|aac)\s*:\s*['\"]{2}\s*\+\s*((?:m?url)\d+)\s*\+\s*['\"]([^'\"]*)['\"]""",
                RegexOption.IGNORE_CASE,
            ).find(normalized)
            if (reverseExpression != null) {
                val url = variables[reverseExpression.groupValues[1]].orEmpty() + reverseExpression.groupValues[2]
                url.takeIf { it.startsWith("http") }?.let { return unescape(it) }
            }
            val directPatterns = listOf(
                Regex("""(?:mp3|m4a|oga|aac)\s*:\s*['\"](https?://[^'\"]+)['\"]""", RegexOption.IGNORE_CASE),
                Regex("""<(?:audio|video|source)[^>]+src\s*=\s*['\"]([^'\"]+)['\"]""", RegexOption.IGNORE_CASE),
            )
            return directPatterns.firstNotNullOfOrNull { pattern ->
                pattern.find(normalized)?.groupValues?.getOrNull(1)?.takeIf { it.startsWith("http") }
            }?.let(::unescape)
        }

        /**
         * 70ts 部分书籍仍返回蜻蜓 FM 已失效的 redirect 鉴权地址，这类地址会稳定返回 HTTP 400。
         * 这里只屏蔽明确失效的 redirect 路径，保留 vohwod-sign.qtfm.cn 等仍可播放的签名直链。
         *
         * @author long
         */
        internal fun isUnsupportedQingtingRedirect(url: String): Boolean {
            // 蜻蜓 redirect 的节目路径含未转义竖线，java.net.URI 会拒绝解析，需交给播放器同源的 OkHttp URL 解析器。
            val uri = url.toHttpUrlOrNull() ?: return false
            if (!uri.host.equals("audio.qtfm.cn", ignoreCase = true)) return false
            val path = uri.encodedPath.trimEnd('/')
            return path == "/audiostream/redirect" || path.startsWith("/audiostream/redirect/")
        }

        private fun unescape(value: String): String = value.replace("&amp;", "&")

        private fun encodeNonAsciiPath(url: String): String {
            if (!url.any { it.code > 127 }) return url
            val uri = URI(url)
            val path = uri.path.split('/').joinToString("/") { segment ->
                if (segment.any { it.code > 127 }) URLEncoder.encode(segment, "UTF-8").replace("+", "%20") else segment
            }
            return URI(uri.scheme, uri.authority, path, uri.query, uri.fragment).toASCIIString()
        }
    }
}
