package com.tingshu.app.core.player

import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.source.SourceDefinition
import java.util.UUID

/**
 * 当前播放目录的进程内状态。目录可能有数百章，不经 Binder 传输；播放服务和页面在同一进程内按 ID 取用。
 *
 * @author long
 */
object PlaybackQueueStore {
    @Volatile
    private var activeQueue: QueueContext? = null

    data class QueueContext(
        val id: String = UUID.randomUUID().toString(),
        val episodes: List<Episode>,
        val bookTitle: String,
        val source: SourceDefinition?,
        val cover: String,
        val author: String,
        val bookUrl: String,
        val currentIndex: Int,
        val episodePageUrls: List<String> = emptyList(),
        val loadedStartPage: Int = 0,
        val loadedEndPage: Int = 0,
        val resolving: Boolean = false,
        val error: String? = null,
    )

    fun install(
        episodes: List<Episode>,
        bookTitle: String,
        source: SourceDefinition?,
        cover: String,
        author: String,
        bookUrl: String,
        currentIndex: Int,
        episodePageUrls: List<String> = emptyList(),
        currentPageIndex: Int = 0,
    ): QueueContext {
        require(episodes.isNotEmpty()) { "播放目录不能为空" }
        val queue = QueueContext(
            episodes = episodes.toList(),
            bookTitle = bookTitle,
            source = source,
            cover = cover,
            author = author,
            bookUrl = bookUrl,
            currentIndex = currentIndex.coerceIn(episodes.indices),
            episodePageUrls = episodePageUrls.toList(),
            loadedStartPage = currentPageIndex.coerceAtLeast(0),
            loadedEndPage = currentPageIndex.coerceAtLeast(0),
        )
        activeQueue = queue
        return queue
    }

    fun get(id: String): QueueContext? = activeQueue?.takeIf { it.id == id }

    fun snapshot(): QueueContext? = activeQueue

    fun updateIndex(id: String, index: Int): QueueContext? {
        val current = get(id) ?: return null
        if (index !in current.episodes.indices) return null
        return current.copy(currentIndex = index).also { activeQueue = it }
    }

    fun updateEpisodes(id: String, episodes: List<Episode>): QueueContext? {
        val current = get(id) ?: return null
        if (episodes.isEmpty()) return current
        val currentLink = current.episodes.getOrNull(current.currentIndex)?.link
        val updatedIndex = currentLink
            ?.let { link -> episodes.indexOfFirst { it.link == link }.takeIf { it >= 0 } }
            ?: current.currentIndex.coerceIn(episodes.indices)
        return current.copy(episodes = episodes.toList(), currentIndex = updatedIndex)
            .also { activeQueue = it }
    }

    fun appendEpisodes(id: String, episodes: List<Episode>, pageIndex: Int): QueueContext? {
        val current = get(id) ?: return null
        if (episodes.isEmpty()) return current
        val existing = current.episodes.map { it.link }.toSet()
        val appended = episodes.filter { it.link !in existing }
        return current.copy(
            episodes = current.episodes + appended,
            loadedEndPage = maxOf(current.loadedEndPage, pageIndex),
        ).also { activeQueue = it }
    }

    fun prependEpisodes(id: String, episodes: List<Episode>, pageIndex: Int): QueueContext? {
        val current = get(id) ?: return null
        if (episodes.isEmpty()) return current
        val existing = current.episodes.map { it.link }.toSet()
        val prepended = episodes.filter { it.link !in existing }
        return current.copy(
            episodes = prepended + current.episodes,
            currentIndex = current.currentIndex + prepended.size,
            loadedStartPage = minOf(current.loadedStartPage, pageIndex),
        ).also { activeQueue = it }
    }

    fun updateState(id: String, resolving: Boolean, error: String? = null): QueueContext? {
        val current = get(id) ?: return null
        return current.copy(resolving = resolving, error = error).also { activeQueue = it }
    }
}
