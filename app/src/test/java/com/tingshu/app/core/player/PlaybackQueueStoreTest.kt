package com.tingshu.app.core.player

import com.tingshu.app.data.model.Episode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueStoreTest {

    @Test
    fun install_clampsIndexAndRejectsUnknownQueue() {
        val queue = installQueue(currentIndex = 99)

        assertEquals(2, queue.currentIndex)
        assertEquals(queue, PlaybackQueueStore.get(queue.id))
        assertNull(PlaybackQueueStore.get("unknown"))
    }

    @Test
    fun updateIndex_rejectsOutOfRangeWithoutChangingCurrentChapter() {
        val queue = installQueue(currentIndex = 1)

        assertNull(PlaybackQueueStore.updateIndex(queue.id, 3))
        assertEquals(1, PlaybackQueueStore.snapshot()?.currentIndex)
        assertEquals(0, PlaybackQueueStore.updateIndex(queue.id, 0)?.currentIndex)
    }

    @Test
    fun updateEpisodes_keepsCurrentChapterByStableLink() {
        val queue = installQueue(currentIndex = 1)
        val expanded = listOf(
            Episode("序章", "episode-0"),
            Episode("第一章", "episode-1"),
            Episode("第二章", "episode-2"),
            Episode("第三章", "episode-3"),
        )

        val updated = PlaybackQueueStore.updateEpisodes(queue.id, expanded)

        assertEquals("episode-2", updated?.episodes?.get(updated.currentIndex)?.link)
        assertEquals(2, updated?.currentIndex)
    }

    @Test
    fun updateState_survivesControllerReconnectionSnapshot() {
        val queue = installQueue(currentIndex = 0)

        PlaybackQueueStore.updateState(queue.id, resolving = true)
        assertTrue(PlaybackQueueStore.snapshot()?.resolving == true)

        PlaybackQueueStore.updateState(queue.id, resolving = false, error = "解析失败")
        val snapshot = PlaybackQueueStore.snapshot()
        assertFalse(snapshot?.resolving ?: true)
        assertEquals("解析失败", snapshot?.error)
    }

    @Test
    fun prependAndAppendEpisodes_keepCurrentChapterStable() {
        val queue = installQueue(currentIndex = 0)
        val prepended = PlaybackQueueStore.prependEpisodes(
            queue.id,
            listOf(Episode("前一章", "episode-0")),
            pageIndex = 0,
        )
        assertEquals("episode-1", prepended?.episodes?.get(prepended.currentIndex)?.link)
        assertEquals(1, prepended?.currentIndex)
        assertEquals(0, prepended?.loadedStartPage)

        val appended = PlaybackQueueStore.appendEpisodes(
            queue.id,
            listOf(Episode("后一章", "episode-4")),
            pageIndex = 2,
        )
        assertEquals("episode-4", appended?.episodes?.last()?.link)
        assertEquals(2, appended?.loadedEndPage)
    }

    private fun installQueue(currentIndex: Int): PlaybackQueueStore.QueueContext {
        return PlaybackQueueStore.install(
            episodes = listOf(
                Episode("第一章", "episode-1"),
                Episode("第二章", "episode-2"),
                Episode("第三章", "episode-3"),
            ),
            bookTitle = "测试书籍",
            source = null,
            cover = "",
            author = "long",
            bookUrl = "book-1",
            currentIndex = currentIndex,
        )
    }
}
