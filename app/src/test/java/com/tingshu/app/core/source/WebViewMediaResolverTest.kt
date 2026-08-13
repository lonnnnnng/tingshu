package com.tingshu.app.core.source

import com.tingshu.app.data.source.NetworkSpec
import com.tingshu.app.data.source.SourceDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewMediaResolverTest {

    @Test
    fun mediaCandidate_acceptsSignedMediaUrlAndAudioRequest() {
        assertTrue(WebViewMediaResolver.isMediaCandidate("https://media.example/book/1.m4a?token=abc"))
        assertTrue(
            WebViewMediaResolver.isMediaCandidate(
                "https://media.example/stream?id=1",
                mapOf("Accept" to "audio/webm,audio/*;q=0.9"),
            ),
        )
    }

    @Test
    fun mediaCandidate_rejectsPageAndUnsafeScheme() {
        assertFalse(WebViewMediaResolver.isMediaCandidate("https://source.example/play/1.html"))
        assertFalse(WebViewMediaResolver.isMediaCandidate("file:///sdcard/private.mp3"))
    }

    @Test
    fun playbackHeaders_prefersCapturedContextAndKeepsSourceUserAgentFallback() {
        val source = SourceDefinition(network = NetworkSpec(userAgent = "Source UA"))
        val headers = WebViewMediaResolver.playbackHeaders(
            episodeLink = "https://source.example/play/1",
            source = source,
            capturedHeaders = mapOf(
                "referer" to "https://source.example/iframe/1",
                "Origin" to "https://source.example",
            ),
            browserUserAgent = "Browser UA",
        )

        assertEquals("https://source.example/iframe/1", headers["Referer"])
        assertEquals("https://source.example", headers["Origin"])
        assertEquals("Source UA", headers["User-Agent"])
    }

    @Test
    fun playbackHeaders_usesBrowserUserAgentWhenSourceDoesNotSpecifyOne() {
        val headers = WebViewMediaResolver.playbackHeaders(
            episodeLink = "https://source.example/play/1",
            source = SourceDefinition(),
            capturedHeaders = emptyMap(),
            browserUserAgent = "Browser UA",
        )

        assertEquals("Browser UA", headers["User-Agent"])
    }
}
