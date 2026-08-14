package com.tingshu.app.core.source

import com.tingshu.app.core.network.OkHttpTransport
import com.tingshu.app.core.source.v2.Qilin70AudioResolver
import com.tingshu.app.data.model.ResolvedAudio
import com.tingshu.app.data.source.AudioStrategyType
import com.tingshu.app.data.source.RequestSpec
import com.tingshu.app.data.source.SourceDefinition
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

/**
 * V2 音频策略链按本地配置顺序逐项执行。每项失败会保留阶段原因并进入下一项，
 * 所有策略耗尽后才向播放页报告失败，避免某个快速策略掩盖可用的站点适配器。
 *
 * @author long
 */
object AudioUrlResolver {
    private val transport = OkHttpTransport()

    suspend fun resolve(episodeLink: String, source: SourceDefinition?): ResolvedAudio = withContext(Dispatchers.IO) {
        val definition = source ?: throw AudioResolutionException("章节没有关联 V2 书源")
        val failures = mutableListOf<String>()
        for (strategy in definition.audio.strategies) {
            try {
                val resolved = when (strategy.type) {
                    AudioStrategyType.DIRECT_MEDIA -> resolveDirect(episodeLink, definition)
                    AudioStrategyType.HTML_MEDIA_TAG -> resolveMediaTag(episodeLink, definition)
                    AudioStrategyType.BUILT_IN -> when (strategy.resolverId) {
                        "qilin70" -> Qilin70AudioResolver(transport).resolve(episodeLink, definition)
                        else -> throw AudioResolutionException("未知内置解析器: ${strategy.resolverId}")
                    }
                    AudioStrategyType.WEBVIEW_MEDIA_CAPTURE ->
                        WebViewMediaResolver.resolve(episodeLink, definition, strategy.timeoutMs)
                }
                // 失效 redirect 不应继续交给 Media3，否则用户只能看到缺少业务含义的 HTTP 400。
                if (Qilin70AudioResolver.isUnsupportedQingtingRedirect(resolved.url)) {
                    throw UnsupportedAudioLineException("该书音频线路已失效，请选择其他书籍")
                }
                return@withContext resolved
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: UnsupportedAudioLineException) {
                throw exception
            } catch (exception: Exception) {
                failures += "${strategy.type}: ${exception.message.orEmpty()}"
            }
        }
        throw AudioResolutionException("音频策略全部失败: ${failures.joinToString(" | ")}")
    }

    private fun resolveDirect(episodeLink: String, source: SourceDefinition): ResolvedAudio {
        val path = runCatching { URI(episodeLink).path.lowercase() }.getOrDefault("")
        if (DIRECT_MEDIA_EXTENSIONS.none(path::endsWith)) throw AudioResolutionException("章节地址不是媒体直链")
        return ResolvedAudio(episodeLink, playbackHeaders(episodeLink, source))
    }

    private suspend fun resolveMediaTag(episodeLink: String, source: SourceDefinition): ResolvedAudio {
        val response = transport.execute(RequestSpec(url = episodeLink), source.network, episodeLink)
        val document = Jsoup.parse(response.body, response.finalUrl)
        val rawUrl = document.selectFirst("audio[src],video[src],audio source[src],video source[src]")
            ?.attr("src").orEmpty()
        if (rawUrl.isBlank()) throw AudioResolutionException("章节 HTML 未找到媒体标签")
        return ResolvedAudio(
            url = com.tingshu.app.core.source.v2.SourceEngine.resolveUrl(response.finalUrl, rawUrl),
            headers = playbackHeaders(episodeLink, source),
        )
    }

    private fun playbackHeaders(episodeLink: String, source: SourceDefinition): Map<String, String> = buildMap {
        put("Referer", episodeLink)
        source.network.userAgent.takeIf(String::isNotBlank)?.let { put("User-Agent", it) }
    }

    private val DIRECT_MEDIA_EXTENSIONS = setOf(".mp3", ".m4a", ".aac", ".wav", ".flac", ".m3u8")
}

class AudioResolutionException(message: String) : Exception(message)

class UnsupportedAudioLineException(message: String) : Exception(message)
