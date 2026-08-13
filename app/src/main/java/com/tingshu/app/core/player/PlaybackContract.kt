package com.tingshu.app.core.player

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.media3.session.SessionCommand
import com.tingshu.app.data.model.ResolvedAudio

/** 页面与播放服务之间的命令契约，媒体请求上下文不能塞进公开 MediaItem URI。 */
object PlaybackContract {
    const val ACTION_PLAY_RESOLVED = "com.tingshu.app.action.PLAY_RESOLVED"
    val playResolvedCommand = SessionCommand(ACTION_PLAY_RESOLVED, Bundle.EMPTY)

    private const val KEY_URL = "url"
    private const val KEY_HEADERS = "headers"
    private const val KEY_COOKIES = "cookies"
    private const val KEY_TITLE = "title"
    private const val KEY_AUTHOR = "author"
    private const val KEY_COVER = "cover"
    private const val KEY_START_POSITION = "start_position"
    private const val KEY_BOOK_TITLE = "book_title"
    private const val KEY_BOOK_URL = "book_url"
    private const val KEY_EPISODE_URL = "episode_url"
    private const val KEY_SOURCE_CODE = "source_code"
    private const val KEY_SOURCE_NAME = "source_name"

    fun playArguments(
        audio: ResolvedAudio,
        title: String,
        author: String,
        cover: String,
        startPositionMs: Long,
        historyContext: PlaybackHistoryStore.HistoryContext,
    ): Bundle = bundleOf(
        KEY_URL to audio.url,
        KEY_HEADERS to Bundle().apply { audio.headers.forEach(::putString) },
        KEY_COOKIES to audio.cookies,
        KEY_TITLE to title,
        KEY_AUTHOR to author,
        KEY_COVER to cover,
        KEY_START_POSITION to startPositionMs,
        KEY_BOOK_TITLE to historyContext.title,
        KEY_BOOK_URL to historyContext.bookUrl,
        KEY_EPISODE_URL to historyContext.episodeUrl,
        KEY_SOURCE_CODE to historyContext.sourceCode,
        KEY_SOURCE_NAME to historyContext.sourceName,
    )

    data class PlayRequest(
        val audio: ResolvedAudio,
        val title: String,
        val author: String,
        val cover: String,
        val startPositionMs: Long,
        val historyContext: PlaybackHistoryStore.HistoryContext,
    )

    @Suppress("DEPRECATION")
    fun parsePlayRequest(arguments: Bundle): PlayRequest? {
        val url = arguments.getString(KEY_URL).orEmpty()
        if (url.isBlank()) return null
        val headerBundle = arguments.getBundle(KEY_HEADERS)
        val headers = headerBundle?.keySet()?.associateWith { headerBundle.getString(it).orEmpty() }.orEmpty()
        return PlayRequest(
            audio = ResolvedAudio(url = url, headers = headers, cookies = arguments.getString(KEY_COOKIES).orEmpty()),
            title = arguments.getString(KEY_TITLE).orEmpty(),
            author = arguments.getString(KEY_AUTHOR).orEmpty(),
            cover = arguments.getString(KEY_COVER).orEmpty(),
            startPositionMs = arguments.getLong(KEY_START_POSITION).coerceAtLeast(0L),
            historyContext = PlaybackHistoryStore.HistoryContext(
                title = arguments.getString(KEY_BOOK_TITLE).orEmpty(),
                bookUrl = arguments.getString(KEY_BOOK_URL).orEmpty(),
                episodeTitle = arguments.getString(KEY_TITLE).orEmpty(),
                episodeUrl = arguments.getString(KEY_EPISODE_URL).orEmpty(),
                cover = arguments.getString(KEY_COVER).orEmpty(),
                sourceCode = arguments.getString(KEY_SOURCE_CODE).orEmpty(),
                sourceName = arguments.getString(KEY_SOURCE_NAME).orEmpty(),
            ),
        )
    }
}
