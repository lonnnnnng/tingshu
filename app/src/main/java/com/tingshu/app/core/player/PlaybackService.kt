package com.tingshu.app.core.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tingshu.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 唯一持有 ExoPlayer 的后台播放服务。页面销毁时 Controller 可以断开，声音与系统媒体会话继续存活。
 *
 * @author long
 */
class PlaybackService : MediaSessionService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var httpDataSourceFactory: DefaultHttpDataSource.Factory
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        httpDataSourceFactory = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setSessionActivity(sessionActivity)
            .build()

        // 服务持有播放器后，Activity 被系统销毁也必须持续保存当前章节进度。
        serviceScope.launch {
            while (true) {
                delay(5_000)
                PlaybackHistoryStore.persist(player)
            }
        }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) PlaybackHistoryStore.persist(player)
            }
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        PlaybackHistoryStore.persist(player)
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        super.onDestroy()
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                // 解析后的真实 URL 携带 Cookie/Header，只允许本应用页面交给服务。
                .apply {
                    if (controller.packageName == packageName) add(PlaybackContract.playResolvedCommand)
                }
                .build()
            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                // 下一章尚需重新解析真实 URL，服务队列只有当前章，不能向系统发布无效切章能力。
                .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
                .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .remove(Player.COMMAND_SEEK_TO_NEXT)
                .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .build()
            return MediaSession.ConnectionResult.accept(
                commands,
                playerCommands,
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != PlaybackContract.ACTION_PLAY_RESOLVED) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            if (controller.packageName != packageName) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
            }
            val request = PlaybackContract.parsePlayRequest(args)
                ?: return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
            playResolved(request)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun playResolved(request: PlaybackContract.PlayRequest) {
        // 切章必须先保存旧章节，再替换历史上下文，避免新章节 URL 写入上一章的末尾位置。
        PlaybackHistoryStore.persist(player)
        val requestHeaders = request.audio.headers.toMutableMap()
        if (request.audio.cookies.isNotBlank()) requestHeaders["Cookie"] = request.audio.cookies
        httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
        val item = MediaItem.Builder()
            .setUri(request.audio.url)
            // mediaId 使用稳定章节 URL，服务可据此阻止异步回调把相邻章节进度写串。
            .setMediaId(request.historyContext.episodeUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(request.title)
                    .setArtist(request.author)
                    .setArtworkUri(request.cover.takeIf { it.isNotBlank() }?.let(Uri::parse))
                    .build(),
            )
            .build()
        player.setMediaItem(item, request.startPositionMs)
        // setMediaItem 会同步触发暂停回调；等旧上下文完成最后一次落盘后再绑定新章节。
        PlaybackHistoryStore.update(request.historyContext)
        player.prepare()
        player.play()
    }
}
