package com.tingshu.app.core.source

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.tingshu.app.data.model.ResolvedAudio
import com.tingshu.app.data.source.SourceDefinition
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONTokener

/**
 * 使用不可见 WebView 执行动态播放器页面，并捕获页面实际发出的媒体请求。
 *
 * 该兜底只读取请求信息，不向不可信页面暴露 Native JavaScript 接口；每次解析完成后
 * 都销毁 WebView，避免不同书源共享页面状态或把过期媒体回调带到下一章节。
 *
 * @author long
 */
object WebViewMediaResolver {
    private const val DEFAULT_TIMEOUT_MS = 15_000L
    private const val DOM_POLL_INTERVAL_MS = 700L
    private val sessionMutex = Mutex()

    private lateinit var applicationContext: Context

    fun initialize(context: Context) {
        applicationContext = context.applicationContext
    }

    suspend fun resolve(
        episodeLink: String,
        source: SourceDefinition?,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): ResolvedAudio {
        check(::applicationContext.isInitialized) { "WebView 音频解析器尚未初始化" }
        require(isHttpUrl(episodeLink)) { "WebView 仅支持 HTTP(S) 章节地址" }

        // WebView 只能在主线程操作，同时串行会话可避免全局 CookieManager 状态串源。
        return sessionMutex.withLock {
            val capturedRequest = CompletableDeferred<CapturedMediaRequest>()
            val candidateHeaders = ConcurrentHashMap<String, Map<String, String>>()
            val browserUserAgent = withContext(Dispatchers.Main.immediate) {
                source?.network?.userAgent?.takeIf { it.isNotBlank() }
                    ?: WebSettings.getDefaultUserAgent(applicationContext)
            }
            val webView = withContext(Dispatchers.Main.immediate) {
                createWebView(episodeLink, source, browserUserAgent, candidateHeaders)
            }
            try {
                withContext(Dispatchers.Main.immediate) {
                    val initialHeaders = source?.network?.userAgent
                        ?.takeIf { it.isNotBlank() }
                        ?.let { mapOf("User-Agent" to it) }
                        .orEmpty()
                    webView.loadUrl(episodeLink, initialHeaders)
                }

                val capture = withTimeout(timeoutMs) {
                    while (!capturedRequest.isCompleted) {
                        withContext(Dispatchers.Main.immediate) {
                            inspectDomAndStartPlayback(webView, candidateHeaders, capturedRequest)
                        }
                        delay(DOM_POLL_INTERVAL_MS)
                    }
                    capturedRequest.await()
                }
                withContext(Dispatchers.Main.immediate) {
                    val cookies = CookieManager.getInstance().getCookie(capture.url).orEmpty()
                    ResolvedAudio(
                        url = capture.url,
                        headers = playbackHeaders(
                            episodeLink = episodeLink,
                            source = source,
                            capturedHeaders = capture.headers,
                            browserUserAgent = browserUserAgent,
                        ),
                        cookies = cookies,
                    )
                        .also {
                            android.util.Log.d(
                                "TingShu",
                                "WebView mediaHost=${safeHost(capture.url)} " +
                                    "headers=${it.headers.keys.sorted()} cookie=${cookies.isNotBlank()}",
                            )
                        }
                }
            } catch (exception: Exception) {
                if (exception is kotlinx.coroutines.TimeoutCancellationException) {
                    throw AudioResolutionException("动态播放器在 ${timeoutMs / 1_000} 秒内没有可播放音频")
                }
                throw exception
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                    webView.removeAllViews()
                    webView.destroy()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(
        episodeLink: String,
        source: SourceDefinition?,
        browserUserAgent: String,
        candidateHeaders: ConcurrentHashMap<String, Map<String, String>>,
    ): WebView {
        val allowedHosts = setOfNotNull(
            Uri.parse(episodeLink).host?.lowercase(Locale.ROOT),
            source?.baseUrl?.takeIf(::isHttpUrl)?.let { Uri.parse(it).host?.lowercase(Locale.ROOT) },
        )
        return WebView(applicationContext).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                loadsImagesAutomatically = false
                blockNetworkImage = true
                mediaPlaybackRequiresUserGesture = false
                // 自定义书源的 HTTPS 页面可能运行时下发 HTTP 音频 CDN；这里保留混合媒体能力，
                // 但导航仍只允许章节域及书源域，且最终只接受已进入可播放状态的媒体元素。
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                userAgentString = browserUserAgent
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    if (!isHttpUrl(uri.toString())) return true
                    if (!request.isForMainFrame) return false
                    val targetHost = uri.host?.lowercase(Locale.ROOT) ?: return true
                    return allowedHosts.none { targetHost == it || targetHost.endsWith(".$it") }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest,
                ): WebResourceResponse? {
                    val url = request.url.toString()
                    // 部分播放器加载反调试脚本后会主动清空页面；屏蔽它不影响业务媒体请求。
                    if (url.contains("disable-devtool", ignoreCase = true)) {
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                    if (isMediaCandidate(url, request.requestHeaders)) {
                        // 先保存浏览器发出的请求上下文；只有媒体元素进入可播放状态后才采用该 URL。
                        candidateHeaders[url] = request.requestHeaders
                    }
                    return null
                }
            }
        }
    }

    private fun inspectDomAndStartPlayback(
        webView: WebView,
        candidateHeaders: Map<String, Map<String, String>>,
        capturedRequest: CompletableDeferred<CapturedMediaRequest>,
    ) {
        if (capturedRequest.isCompleted) return
        webView.evaluateJavascript(DOM_MEDIA_SCRIPT) { rawResult ->
            val domJson = runCatching { JSONTokener(rawResult).nextValue() as? String }
                .getOrNull()
                .orEmpty()
            val state = runCatching { org.json.JSONObject(domJson) }.getOrNull() ?: return@evaluateJavascript
            val mediaUrl = state.optString("url")
            val readyState = state.optInt("readyState")
            val errorCode = state.optInt("errorCode")
            if (isMediaCandidate(mediaUrl) && readyState >= 2 && errorCode == 0) {
                val headers = candidateHeaders[mediaUrl]
                    ?: candidateHeaders.entries.firstOrNull { (candidateUrl, _) ->
                        mediaUrl.substringBefore('?') == candidateUrl.substringBefore('?')
                    }?.value
                    .orEmpty()
                capturedRequest.complete(CapturedMediaRequest(mediaUrl, headers))
            }
        }
    }

    internal fun isMediaCandidate(url: String, headers: Map<String, String> = emptyMap()): Boolean {
        if (!isHttpUrl(url)) return false
        val normalizedPath = runCatching { URI(url).path.orEmpty().lowercase(Locale.ROOT) }
            .getOrDefault(url.substringBefore('?').lowercase(Locale.ROOT))
        if (MEDIA_EXTENSIONS.any(normalizedPath::endsWith)) return true
        val accept = headers.entries.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value
            .orEmpty()
            .lowercase(Locale.ROOT)
        val destination = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }
            ?.value
            .orEmpty()
        return accept.contains("audio/") || accept.contains("video/") ||
            destination.equals("audio", ignoreCase = true) || destination.equals("video", ignoreCase = true)
    }

    internal fun playbackHeaders(
        episodeLink: String,
        source: SourceDefinition?,
        capturedHeaders: Map<String, String>,
        browserUserAgent: String = "",
    ): Map<String, String> = buildMap {
        put("Referer", capturedHeaders.headerValue("Referer").ifBlank { episodeLink })
        capturedHeaders.headerValue("Origin").takeIf { it.isNotBlank() }?.let { put("Origin", it) }
        capturedHeaders.headerValue("Accept").takeIf { it.isNotBlank() }?.let { put("Accept", it) }
        capturedHeaders.headerValue("User-Agent")
            .ifBlank { source?.network?.userAgent.orEmpty() }
            .ifBlank { browserUserAgent }
            .takeIf { it.isNotBlank() }
            ?.let { put("User-Agent", it) }
    }

    private fun Map<String, String>.headerValue(name: String): String =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()

    private fun isHttpUrl(url: String): Boolean = runCatching {
        val scheme = URI(url).scheme
        scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)
    }.getOrDefault(false)

    private fun safeHost(url: String): String = runCatching { URI(url).host }
        .getOrNull()
        .orEmpty()
        .ifBlank { "unknown" }

    private data class CapturedMediaRequest(
        val url: String,
        val headers: Map<String, String>,
    )

    private val MEDIA_EXTENSIONS = setOf(".mp3", ".m4a", ".aac", ".oga", ".ogg", ".wav", ".flac", ".m3u8")

    private const val DOM_MEDIA_SCRIPT = """
        (() => {
          const media = Array.from(document.querySelectorAll('audio,video'));
          const active = media.find(node => node.currentSrc || node.src) || null;
          const result = () => JSON.stringify({
            url: active ? (active.currentSrc || active.src || '') : '',
            readyState: active ? active.readyState : 0,
            errorCode: active && active.error ? active.error.code : 0
          });
          if (active && active.readyState >= 2 && !active.error) return result();

          // 恋听网页面优先使用 ourl，但该 CDN 偶发 403；同一浏览器会话内重取接口并尝试备用 url。
          const bookMeta = document.querySelector("meta[name='_b']");
          const tokenMeta = document.querySelector("meta[name='_c']");
          const pageMeta = document.querySelector("meta[name='_cp']");
          const payMeta = document.querySelector("meta[name='_p']");
          if (active && active.error && bookMeta && tokenMeta && !active.dataset.tingshuFallbackRequested) {
            active.dataset.tingshuFallbackRequested = '1';
            const body = new URLSearchParams({
              bookId: bookMeta.content,
              isPay: payMeta ? payMeta.content : '1',
              page: pageMeta ? pageMeta.content : '1'
            });
            fetch('/glink', {
              method: 'POST',
              credentials: 'include',
              headers: {'Content-Type': 'application/x-www-form-urlencoded', 'xt': tokenMeta.content},
              body: body.toString()
            }).then(response => response.json()).then(data => {
              const fallback = data.url ? data.url + '?v=' + Date.now() : '';
              if (fallback && fallback !== active.src) {
                active.src = fallback;
                active.load();
                active.play().catch(() => {});
              }
            }).catch(() => {});
          }

          const playButton = document.querySelector(
            '.play-tools-icon-play,.play-btn,.btn-play,[class*=play][role=button],[class*=play]'
          );
          if (playButton && !playButton.dataset.tingshuClicked) {
            playButton.dataset.tingshuClicked = '1';
            playButton.click();
          }
          media.forEach(node => {
            if (typeof node.play === 'function' && node.paused) node.play().catch(() => {});
          });
          return result();
        })()
    """
}
