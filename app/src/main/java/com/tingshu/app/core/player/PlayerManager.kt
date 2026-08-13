package com.tingshu.app.core.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.tingshu.app.data.model.ResolvedAudio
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

    init {
        val token = SessionToken(applicationContext, ComponentName(applicationContext, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(applicationContext, token).buildAsync()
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
        onEnded: () -> Unit,
        onError: (PlaybackException) -> Unit,
        onConnectionError: (Throwable) -> Unit,
    ) {
        this.onConnectionError = onConnectionError
        connectionFailure?.let(onConnectionError)
        withController { mediaController ->
            mediaController.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_READY -> onReady()
                        Player.STATE_ENDED -> onEnded()
                    }
                }

                override fun onPlayerError(error: PlaybackException) = onError(error)
            })
            if (mediaController.playbackState == Player.STATE_READY) onReady()
        }
    }

    /** 动态解析结果经受控命令交给 Service，Cookie/Header 不会暴露到系统 MediaItem。 */
    fun play(
        audio: ResolvedAudio,
        title: String = "",
        author: String = "",
        cover: String = "",
        startPositionMs: Long = 0L,
        historyContext: PlaybackHistoryStore.HistoryContext,
    ) {
        withController { mediaController ->
            mediaController.sendCustomCommand(
                PlaybackContract.playResolvedCommand,
                PlaybackContract.playArguments(audio, title, author, cover, startPositionMs, historyContext),
            )
        }
    }

    fun pause() = withController(MediaController::pause)
    fun resume() = withController(MediaController::play)
    fun seekTo(position: Long) = withController { it.seekTo(position) }
    fun seekBy(offsetMs: Long) = withController { it.seekTo((it.currentPosition + offsetMs).coerceAtLeast(0L)) }
    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    fun release() {
        pendingActions.clear()
        controller = null
        onConnectionError = null
        MediaController.releaseFuture(controllerFuture)
    }

    val isPlaying: Boolean get() = controller?.isPlaying == true
    val currentPosition: Long get() = controller?.currentPosition ?: 0L
    val duration: Long get() = controller?.duration ?: 0L

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let(action) ?: pendingActions.add(action)
    }
}
