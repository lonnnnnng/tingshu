package com.tingshu.app.core.source

import com.tingshu.app.core.source.v2.Qilin70AudioResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
            Qilin70AudioResolver.parseEmbeddedMediaUrl(html),
        )
    }

    @Test
    fun `extracts media url from html source tag`() {
        val html = """<audio><source src="https://cdn.example.com/episode.m4a"></audio>"""

        assertEquals(
            "https://cdn.example.com/episode.m4a",
            Qilin70AudioResolver.parseEmbeddedMediaUrl(html),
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
            Qilin70AudioResolver.parseEmbeddedMediaUrl(html),
        )
    }

    @Test
    fun `joins mobile 70ts literal prefix with murl suffix`() {
        val html = """
            <script>
              murl6713990569 = '.mp3';
              \$(this).jPlayer("setMedia", {
                mp3:'https://audio.example/凡人修仙传/0001'+murl6713990569+''
              });
            </script>
        """.trimIndent()

        assertEquals(
            "https://audio.example/凡人修仙传/0001.mp3",
            Qilin70AudioResolver.parseEmbeddedMediaUrl(html),
        )
    }

    @Test
    fun `rejects only invalid qingting redirect urls`() {
        assertTrue(
            Qilin70AudioResolver.isUnsupportedQingtingRedirect(
                "https://audio.qtfm.cn/audiostream/redirect/530334/33321044|e|162?access_token=expired",
            ),
        )
        assertTrue(
            Qilin70AudioResolver.isUnsupportedQingtingRedirect(
                "https://audio.qtfm.cn/audiostream/redirect?channel_id=530334",
            ),
        )
        assertFalse(
            Qilin70AudioResolver.isUnsupportedQingtingRedirect(
                "https://vohwod-sign.qtfm.cn/m4a/audio_24.m4a?auth_key=valid",
            ),
        )
        assertFalse(Qilin70AudioResolver.isUnsupportedQingtingRedirect("https://audio.example.com/book.mp3"))
    }
}
