package com.tingshu.app.core.player

import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.model.WebSource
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
        val source: WebSource?,
        val cover: String,
        val author: String,
        val bookUrl: String,
        val currentIndex: Int,
        val resolving: Boolean = false,
        val error: String? = null,
    )

    fun install(
        episodes: List<Episode>,
        bookTitle: String,
        source: WebSource?,
        cover: String,
        author: String,
        bookUrl: String,
        currentIndex: Int,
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

    fun updateState(id: String, resolving: Boolean, error: String? = null): QueueContext? {
        val current = get(id) ?: return null
        return current.copy(resolving = resolving, error = error).also { activeQueue = it }
    }
}
