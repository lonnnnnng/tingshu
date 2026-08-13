package com.tingshu.app.core.source

import com.tingshu.app.core.network.HttpClient
import com.tingshu.app.data.model.ResolvedAudio
import com.tingshu.app.data.model.WebSource
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 音频地址解析器
 *
 * 麒麟听书网等站点的章节链接是 HTML 播放页，真实音频地址在播放器 iframe 里。
 * 解析链路：
 *   章节链接(mp3页) -> 提取 player iframe -> 带 Referer 抓 player 页
 *   -> 优先还原播放器 setMedia 表达式，旧页面再回退到 url/murl 变量拼接
 */
object AudioUrlResolver {

    /**
     * 从章节链接解析真实音频地址。
     * 若链接本身就是音频文件（.mp3/.m4a/.aac 结尾）则直接返回。
     */
    suspend fun resolve(episodeLink: String, source: WebSource?): ResolvedAudio = withContext(Dispatchers.IO) {
        val lower = episodeLink.lowercase()
        if (DIRECT_MEDIA_EXTENSIONS.any { lower.substringBefore('?').endsWith(it) }) {
            return@withContext ResolvedAudio(
                url = episodeLink,
                headers = playbackHeaders(episodeLink, source),
            )
        }
        android.util.Log.d("TingShu", "AudioUrlResolver.resolve link=$episodeLink")
        val resolved = try {
            resolveFromPlayerPage(episodeLink, source)
        } catch (exception: Exception) {
            if (exception is CancellationException) throw exception
            // 静态 HTML 解析是快速路径；动态 token、XHR 或反爬页面统一交给受控 WebView 兜底。
            android.util.Log.w(
                "TingShu",
                "Static audio resolution failed, fallback to WebView: ${exception.message}",
            )
            WebViewMediaResolver.resolve(episodeLink, source)
        }
        android.util.Log.d("TingShu", "AudioUrlResolver resolvedHost=${safeHost(resolved.url)}")
        return@withContext resolved
    }

    private fun resolveFromPlayerPage(episodeLink: String, source: WebSource?): ResolvedAudio {
        val ua = source?.userAgent ?: ""

        // 1. 抓章节播放页，找 iframe
        val pageHtml = HttpClient.get(episodeLink, ua)
        parseEmbeddedMediaUrl(pageHtml)?.let { mediaUrl ->
            return ResolvedAudio(
                url = encodeChinese(mediaUrl),
                headers = playbackHeaders(episodeLink, source),
            )
        }
        val iframeMatch = Regex("""<iframe[^>]*src="(/player/[^"]+)"""", RegexOption.IGNORE_CASE).find(pageHtml)
            ?: Regex("""src="([^"]*player[^"]+)"""", RegexOption.IGNORE_CASE).find(pageHtml)
        val iframePath = iframeMatch?.groupValues?.get(1)
            ?: throw AudioResolutionException("章节页未找到播放器入口")

        val domainBase = Regex("(https?://[^/]+)").find(episodeLink)?.groupValues?.get(1) ?: ""
        val playerUrl = if (iframePath.startsWith("http")) iframePath else domainBase + iframePath

        // 2. 抓 player 页，提取音频 URL 变量
        android.util.Log.d("TingShu", "AudioUrlResolver playerUrl=$playerUrl")
        val playerHtml = HttpClient.get(playerUrl, ua, referer = episodeLink)
        android.util.Log.d("TingShu", "AudioUrlResolver playerHtmlLen=${playerHtml.length} head=${playerHtml.take(200)}")
        var base = ""
        var suffix = ""
        // url 变量可能偶发为空，重试获取
        for (attempt in 0 until 4) {
            val ph = if (attempt == 0) playerHtml else HttpClient.get(playerUrl, ua, referer = episodeLink)
            parseEmbeddedMediaUrl(ph)?.let { embeddedUrl ->
                return ResolvedAudio(
                    url = encodeChinese(embeddedUrl),
                    headers = playbackHeaders(episodeLink, source),
                )
            }
            val urlVar = Regex("""(?<![m])url\d+\s*=\s*'([^']+)'""").find(ph)
            val murlVar = Regex("""murl\d+\s*=\s*'([^']+)'""").find(ph)
            val b = urlVar?.groupValues?.get(1) ?: ""
            val suf = murlVar?.groupValues?.get(1) ?: ""
            if (b.isNotBlank()) { base = b; suffix = suf; break }
        }
        if (base.isBlank()) {
            throw AudioResolutionException("播放器未返回真实音频地址")
        }

        return ResolvedAudio(
            url = encodeChinese(base + suffix),
            headers = playbackHeaders(episodeLink, source),
        )
    }

    private fun playbackHeaders(episodeLink: String, source: WebSource?): Map<String, String> {
        return buildMap {
            put("Referer", episodeLink)
            source?.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
        }
    }

    /**
     * 新版 70ts 会把最终地址直接写入 jPlayer 的 mp3/m4a 字段，而旧版才使用
     * urlNNN + murlNNN 变量；两种结构并存时优先取已经完整生成的媒体地址。
     */
    internal fun parseEmbeddedMediaUrl(html: String): String? {
        val normalizedHtml = html.replace("\\/", "/")
        parseConcatenatedMediaUrl(normalizedHtml)?.let { return it }
        val patterns = listOf(
            Regex("""(?:mp3|m4a|oga|aac)\s*:\s*['\"](https?://[^'\"]+)['\"]""", RegexOption.IGNORE_CASE),
            Regex("""<(?:audio|video|source)[^>]+src\s*=\s*['\"]([^'\"]+)['\"]""", RegexOption.IGNORE_CASE),
            Regex("""(?:var\s+)?(?:now|playUrl|audioUrl)\s*=\s*['\"](https?://[^'\"]+)['\"]""", RegexOption.IGNORE_CASE),
        )
        return patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(normalizedHtml)?.groupValues?.getOrNull(1)?.takeIf { it.startsWith("http") }
        }?.replace("&amp;", "&")
    }

    /**
     * 70ts 的 murl 变量只是页面声明的占位后缀，播放器实际会在 setMedia 中拼入
     * 带时效签名的 m4a 后缀；必须以实际播放表达式为准，否则会请求到错误的 mp3 地址。
     */
    private fun parseConcatenatedMediaUrl(html: String): String? {
        val variables = Regex("""(?:var\s+)?(url\d+)\s*=\s*['\"]([^'\"]+)['\"]""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .associate { match -> match.groupValues[1] to match.groupValues[2] }
        if (variables.isEmpty()) return null

        val expression = Regex(
            """(?:mp3|m4a|oga|aac)\s*:\s*['\"]{2}\s*\+\s*(url\d+)\s*\+\s*['\"]([^'\"]+)['\"]""",
            RegexOption.IGNORE_CASE,
        ).find(html) ?: return null
        val baseUrl = variables[expression.groupValues[1]].orEmpty()
        if (!baseUrl.startsWith("http", ignoreCase = true)) return null
        return (baseUrl + expression.groupValues[2]).replace("&amp;", "&")
    }

    private fun safeHost(url: String): String {
        return runCatching { URI(url).host }.getOrNull().orEmpty().ifBlank { "unknown" }
    }

    /** 对 URL 中的中文字符做 URL 编码（音频服务器要求） */
    private fun encodeChinese(url: String): String {
        if (!url.any { it.code > 127 }) return url
        val parts = url.split("/")
        return parts.joinToString("/") { part ->
            if (part.any { it.code > 127 }) URLEncoder.encode(part, "UTF-8") else part
        }
    }

    private val DIRECT_MEDIA_EXTENSIONS = setOf(".mp3", ".m4a", ".aac", ".wav", ".flac", ".m3u8")
}

class AudioResolutionException(message: String) : Exception(message)
