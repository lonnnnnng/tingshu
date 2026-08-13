package com.tingshu.app.core.source

import com.tingshu.app.core.network.HttpClient
import com.tingshu.app.data.model.WebSource
import java.net.URLEncoder

/**
 * 音频地址解析器
 *
 * 麒麟听书网等站点的章节链接是 HTML 播放页，真实音频地址在播放器 iframe 里。
 * 解析链路：
 *   章节链接(mp3页) -> 提取 player iframe -> 带 Referer 抓 player 页
 *   -> 正则提取 `url\d+ = 'xxx'` 和 `murl\d+ = '.mp3'` -> 拼接音频地址
 */
object AudioUrlResolver {

    /**
     * 从章节链接解析真实音频地址。
     * 若链接本身就是音频文件（.mp3/.m4a/.aac 结尾）则直接返回。
     */
    suspend fun resolve(episodeLink: String, source: WebSource?): String {
        val lower = episodeLink.lowercase()
        if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".wav") || lower.endsWith(".flac")) {
            return episodeLink
        }
        android.util.Log.d("TingShu", "AudioUrlResolver.resolve link=$episodeLink")
        try {
            val resolved = resolveFromPlayerPage(episodeLink, source)
            android.util.Log.d("TingShu", "AudioUrlResolver resolved=$resolved")
            return resolved
        } catch (e: Exception) {
            android.util.Log.e("TingShu", "AudioUrlResolver fail: ${e.message}")

            // 兜底：直接返回原链接（可能部分站点链接即音频）
            return episodeLink
        }
    }

    private suspend fun resolveFromPlayerPage(episodeLink: String, source: WebSource?): String {
        val ua = source?.userAgent ?: ""
        val referer = source?.baseUrl ?: ""

        // 1. 抓章节播放页，找 iframe
        val pageHtml = HttpClient.get(episodeLink, ua)
        val iframeMatch = Regex("""<iframe[^>]*src="(/player/[^"]+)"""", RegexOption.IGNORE_CASE).find(pageHtml)
            ?: Regex("""src="([^"]*player[^"]+)"""", RegexOption.IGNORE_CASE).find(pageHtml)
        val iframePath = iframeMatch?.groupValues?.get(1) ?: return episodeLink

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
            val urlVar = Regex("""(?<![m])url\d+\s*=\s*'([^']+)'""").find(ph)
            val murlVar = Regex("""murl\d+\s*=\s*'([^']+)'""").find(ph)
            val b = urlVar?.groupValues?.get(1) ?: ""
            val suf = murlVar?.groupValues?.get(1) ?: ""
            if (b.isNotBlank()) { base = b; suffix = suf; break }
        }
        if (base.isBlank()) return episodeLink

        return encodeChinese(base + suffix)
    }

    /** 对 URL 中的中文字符做 URL 编码（音频服务器要求） */
    private fun encodeChinese(url: String): String {
        if (!url.any { it.code > 127 }) return url
        val parts = url.split("/")
        return parts.joinToString("/") { part ->
            if (part.any { it.code > 127 }) URLEncoder.encode(part, "UTF-8") else part
        }
    }
}
