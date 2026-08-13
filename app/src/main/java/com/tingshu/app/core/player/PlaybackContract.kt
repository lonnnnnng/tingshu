package com.tingshu.app.core.player

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.media3.session.SessionCommand

/** 页面与播放服务之间的轻量命令契约；完整目录保留在同进程的 PlaybackQueueStore。 */
object PlaybackContract {
    const val ACTION_PLAY_QUEUE = "com.tingshu.app.action.PLAY_QUEUE"
    const val ACTION_CHAPTER_STATE = "com.tingshu.app.action.CHAPTER_STATE"
    val playQueueCommand = SessionCommand(ACTION_PLAY_QUEUE, Bundle.EMPTY)
    val chapterStateCommand = SessionCommand(ACTION_CHAPTER_STATE, Bundle.EMPTY)

    private const val KEY_QUEUE_ID = "queue_id"
    private const val KEY_INDEX = "index"
    private const val KEY_START_POSITION = "start_position"
    private const val KEY_RESOLVING = "resolving"
    private const val KEY_ERROR = "error"

    fun playQueueArguments(
        queueId: String,
        index: Int,
        startPositionMs: Long,
    ): Bundle = bundleOf(
        KEY_QUEUE_ID to queueId,
        KEY_INDEX to index,
        KEY_START_POSITION to startPositionMs,
    )

    data class QueueRequest(
        val queueId: String,
        val index: Int,
        val startPositionMs: Long,
    )

    fun parseQueueRequest(arguments: Bundle): QueueRequest? {
        val queueId = arguments.getString(KEY_QUEUE_ID).orEmpty()
        if (queueId.isBlank()) return null
        return QueueRequest(
            queueId = queueId,
            index = arguments.getInt(KEY_INDEX, -1),
            startPositionMs = arguments.getLong(KEY_START_POSITION).coerceAtLeast(0L),
        )
    }

    fun chapterStateArguments(
        queueId: String,
        index: Int,
        resolving: Boolean,
        error: String? = null,
    ): Bundle = bundleOf(
        KEY_QUEUE_ID to queueId,
        KEY_INDEX to index,
        KEY_RESOLVING to resolving,
        KEY_ERROR to error,
    )

    data class ChapterState(
        val queueId: String,
        val index: Int,
        val resolving: Boolean,
        val error: String?,
    )

    fun parseChapterState(arguments: Bundle): ChapterState? {
        val queueId = arguments.getString(KEY_QUEUE_ID).orEmpty()
        if (queueId.isBlank()) return null
        return ChapterState(
            queueId = queueId,
            index = arguments.getInt(KEY_INDEX, -1),
            resolving = arguments.getBoolean(KEY_RESOLVING),
            error = arguments.getString(KEY_ERROR),
        )
    }
}
