package com.tingshu.app.core.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 页面侧 MediaController 门面。真正的 ExoPlayer 位于 PlaybackService，页面销毁只断开控制器。
 *
 * @author long
 */
class PlayerManager(context: Context) {
    private val applicationContext = context.applicationContext
    private val pendingActions = CopyOnWriteArrayList<(MediaController) -> Unit>()
    private val controllerFuture: ListenableFuture<MediaController>

    @Volatile
    private var controller: MediaController? = null
    @Volatile
    private var connectionFailure: Throwable? = null
    private var onConnectionError: ((Throwable) -> Unit)? = null
    private var onChapterState: ((PlaybackContract.ChapterState) -> Unit)? = null

    init {
        val token = SessionToken(applicationContext, ComponentName(applicationContext, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(applicationContext, token)
            .setListener(object : MediaController.Listener {
                override fun onCustomCommand(
                    controller: MediaController,
                    command: SessionCommand,
                    args: android.os.Bundle,
                ): ListenableFuture<SessionResult> {
                    if (command.customAction != PlaybackContract.ACTION_CHAPTER_STATE) {
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
                    }
                    PlaybackContract.parseChapterState(args)?.let { onChapterState?.invoke(it) }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .buildAsync()
        controllerFuture.addListener(
            {
                runCatching { controllerFuture.get() }
                    .onSuccess { connected ->
                        controller = connected
                        pendingActions.forEach { it(connected) }
                        pendingActions.clear()
                    }
                    .onFailure { failure ->
                        connectionFailure = failure
                        pendingActions.clear()
                        onConnectionError?.invoke(failure)
                    }
            },
            ContextCompat.getMainExecutor(applicationContext),
        )
    }

    fun setPlaybackListener(
        onReady: () -> Unit,
        onError: (PlaybackException) -> Unit,
        onConnectionError: (Throwable) -> Unit,
        onChapterState: (PlaybackContract.ChapterState) -> Unit,
    ) {
        this.onConnectionError = onConnectionError
        this.onChapterState = onChapterState
        connectionFailure?.let(onConnectionError)
        withController { mediaController ->
            mediaController.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) onReady()
                }

                override fun onPlayerError(error: PlaybackException) = onError(error)
            })
            if (mediaController.playbackState == Player.STATE_READY) onReady()
        }
    }

    /** 目录只传轻量 ID，避免数百章通过 Binder 触发 TransactionTooLargeException。 */
    fun playQueue(
        queueId: String,
        index: Int,
        startPositionMs: Long = 0L,
    ) {
        withController { mediaController ->
            mediaController.sendCustomCommand(
                PlaybackContract.playQueueCommand,
                PlaybackContract.playQueueArguments(queueId, index, startPositionMs),
            )
        }
    }

    fun pause() = withController(MediaController::pause)
    fun resume() = withController(MediaController::play)
    fun seekTo(position: Long) = withController { it.seekTo(position) }
    fun seekBy(offsetMs: Long) = withController { it.seekTo((it.currentPosition + offsetMs).coerceAtLeast(0L)) }
    fun next() = withController(MediaController::seekToNextMediaItem)
    fun previous() = withController(MediaController::seekToPreviousMediaItem)
    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    fun release() {
        pendingActions.clear()
        controller = null
        onConnectionError = null
        onChapterState = null
        MediaController.releaseFuture(controllerFuture)
    }

    val isPlaying: Boolean get() = controller?.isPlaying == true
    val currentPosition: Long get() = controller?.currentPosition ?: 0L
    val duration: Long get() = controller?.duration ?: 0L

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let(action) ?: pendingActions.add(action)
    }
}
