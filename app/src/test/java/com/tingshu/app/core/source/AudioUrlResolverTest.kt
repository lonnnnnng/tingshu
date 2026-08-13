package com.tingshu.app.core.source

import org.junit.Assert.assertEquals
import org.junit.Test

/** @author long */
class AudioUrlResolverTest {

    @Test
    fun `extracts media url from jplayer config when legacy url variable is empty`() {
        val html = """
            <script>
              var url123 = '';
              var murl123 = '.mp3';
              \$("#jquery_jplayer_1").jPlayer({
                ready: function () {
                  \$(this).jPlayer("setMedia", {
                    mp3:'https:\/\/audio.example.com\/book\/1.mp3?token=abc&amp;x=1'
                  });
                }
              });
            </script>
        """.trimIndent()

        assertEquals(
            "https://audio.example.com/book/1.mp3?token=abc&x=1",
            AudioUrlResolver.parseEmbeddedMediaUrl(html),
        )
    }

    @Test
    fun `extracts media url from html source tag`() {
        val html = """<audio><source src="https://cdn.example.com/episode.m4a"></audio>"""

        assertEquals(
            "https://cdn.example.com/episode.m4a",
            AudioUrlResolver.parseEmbeddedMediaUrl(html),
        )
    }

    @Test
    fun `extracts direct media url from player variable`() {
        val html = """
            <script>
              var vid="20950";
              var now="https://aod.example.com/book/episode.m4a";
              var pn="mp3";
            </script>
        """.trimIndent()

        assertEquals(
            "https://aod.example.com/book/episode.m4a",
            AudioUrlResolver.parseEmbeddedMediaUrl(html),
        )
    }

    @Test
    fun `prefers signed setMedia suffix over legacy murl placeholder`() {
        val html = """
            <script>
              murl8079164098 = '.mp3';
              url8079164098 = 'https://vohwod-sign.qtfm.cn/m4a/audio_24';
              \$(this).jPlayer("setMedia", {
                mp3:''+url8079164098+'.m4a?auth_key=expires-signature&amp;quality=24'
              });
            </script>
        """.trimIndent()

        assertEquals(
            "https://vohwod-sign.qtfm.cn/m4a/audio_24.m4a?auth_key=expires-signature&quality=24",
            AudioUrlResolver.parseEmbeddedMediaUrl(html),
        )
    }
}
