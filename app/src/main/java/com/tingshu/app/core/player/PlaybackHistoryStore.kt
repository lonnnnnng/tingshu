package com.tingshu.app.core.player

import androidx.media3.common.Player
import com.tingshu.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/** @author long */
object PlaybackHistoryStore {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastSequence = AtomicLong(0L)

    @Volatile
    private var context: HistoryContext? = null

    data class HistoryContext(
        val title: String,
        val bookUrl: String,
        val episodeTitle: String,
        val episodeUrl: String,
        val cover: String,
        val sourceCode: String,
        val sourceName: String,
    )

    fun update(context: HistoryContext) {
        this.context = context
    }

    fun persist(player: Player) {
        val snapshot = context ?: return
        if (player.currentMediaItem?.mediaId != snapshot.episodeUrl) return
        val duration = player.duration.coerceAtLeast(0L)
        if (duration <= 0L) return
        val position = player.currentPosition.coerceAtLeast(0L)
        val sequence = nextSequence()
        ioScope.launch {
            AppDatabase.get().historyDao().saveProgress(
                url = snapshot.episodeUrl,
                title = snapshot.title,
                bookUrl = snapshot.bookUrl,
                episodeTitle = snapshot.episodeTitle,
                episodeUrl = snapshot.episodeUrl,
                cover = snapshot.cover,
                sourceCode = snapshot.sourceCode,
                sourceName = snapshot.sourceName,
                position = position,
                duration = duration,
                updatedTime = sequence,
            )
        }
    }

    private fun nextSequence(): Long {
        while (true) {
            val previous = lastSequence.get()
            val next = maxOf(System.currentTimeMillis(), previous + 1)
            if (lastSequence.compareAndSet(previous, next)) return next
        }
    }
}
