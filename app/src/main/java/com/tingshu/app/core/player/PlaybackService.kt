package com.tingshu.app.core.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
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
import com.tingshu.app.core.source.AudioUrlResolver
import com.tingshu.app.App
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.model.ResolvedAudio
import com.tingshu.app.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private lateinit var sessionPlayer: Player
    private var mediaSession: MediaSession? = null
    private var resolveJob: Job? = null
    private var resolutionGeneration = 0L

    override fun onCreate() {
        super.onCreate()
        httpDataSourceFactory = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
        sessionPlayer = QueuePlayer(player)
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, sessionPlayer)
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

            override fun onPlaybackStateChanged(playbackState: Int) {
                // 自动跨章必须由 Service 执行，Activity 被移除后仍能解析下一章并继续播放。
                if (playbackState == Player.STATE_ENDED) requestRelativeChapter(1)
            }
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        PlaybackHistoryStore.persist(player)
        resolveJob?.cancel()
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
                // 完整目录仅允许本应用注册，系统 Controller 只获得标准播放控制。
                .apply {
                    if (controller.packageName == packageName) {
                        add(PlaybackContract.playQueueCommand)
                        add(PlaybackContract.chapterStateCommand)
                    }
                }
                .build()
            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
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
            if (customCommand.customAction != PlaybackContract.ACTION_PLAY_QUEUE) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            if (controller.packageName != packageName) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
            }
            val request = PlaybackContract.parseQueueRequest(args)
                ?: return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
            val queue = PlaybackQueueStore.get(request.queueId)
            if (queue == null || request.index !in queue.episodes.indices) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
            }
            requestChapter(request.queueId, request.index, request.startPositionMs)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun requestRelativeChapter(offset: Int) {
        val queue = PlaybackQueueStore.snapshot() ?: return
        val targetIndex = queue.currentIndex + offset
        if (targetIndex !in queue.episodes.indices) {
            // 懒分页队列在当前页末尾按需抓下一页，避免首次打开详情就请求数百页目录。
            if (offset > 0 && targetIndex == queue.episodes.size && queue.loadedEndPage + 1 < queue.episodePageUrls.size + 1) {
                requestNextPage(queue)
            } else if (offset < 0 && targetIndex < 0 && queue.loadedStartPage > 0) {
                requestPreviousPage(queue)
            }
            return
        }
        requestChapter(queue.id, targetIndex, 0L)
    }

    private fun requestNextPage(queue: PlaybackQueueStore.QueueContext) {
        val nextPage = queue.loadedEndPage + 1
        val source = queue.source ?: return
        queue.episodePageUrls.getOrNull(nextPage - 1) ?: return
        val requestGeneration = ++resolutionGeneration
        resolveJob?.cancel()
        resolveJob = serviceScope.launch {
            try {
                val nextEpisodes = App.instance.sourceRepository.fetchEpisodePage(
                    BookDetail(
                        title = queue.bookTitle,
                        cover = queue.cover,
                        author = queue.author,
                        detailUrl = queue.bookUrl,
                        source = source,
                        episodePageUrls = queue.episodePageUrls,
                    ),
                    nextPage,
                )
                if (requestGeneration != resolutionGeneration) return@launch
                val expanded = PlaybackQueueStore.appendEpisodes(queue.id, nextEpisodes, nextPage) ?: return@launch
                requestChapter(expanded.id, expanded.currentIndex + 1, 0L)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                broadcastChapterState(queue, resolving = false, error = exception.message ?: "下一页目录加载失败")
            }
        }
    }

    private fun requestPreviousPage(queue: PlaybackQueueStore.QueueContext) {
        val previousPage = queue.loadedStartPage - 1
        val source = queue.source ?: return
        val requestGeneration = ++resolutionGeneration
        resolveJob?.cancel()
        resolveJob = serviceScope.launch {
            try {
                val previousEpisodes = App.instance.sourceRepository.fetchEpisodePage(
                    BookDetail(
                        title = queue.bookTitle,
                        cover = queue.cover,
                        author = queue.author,
                        detailUrl = queue.bookUrl,
                        source = source,
                        episodePageUrls = queue.episodePageUrls,
                    ),
                    previousPage,
                )
                if (requestGeneration != resolutionGeneration) return@launch
                val expanded = PlaybackQueueStore.prependEpisodes(queue.id, previousEpisodes, previousPage) ?: return@launch
                requestChapter(expanded.id, expanded.currentIndex - 1, 0L)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                broadcastChapterState(queue, resolving = false, error = exception.message ?: "上一页目录加载失败")
            }
        }
    }

    private fun requestChapter(queueId: String, index: Int, startPositionMs: Long) {
        val queue = PlaybackQueueStore.get(queueId) ?: return
        if (index !in queue.episodes.indices) return
        val updatedQueue = PlaybackQueueStore.updateIndex(queueId, index) ?: return
        val episode = updatedQueue.episodes[index]
        val requestGeneration = ++resolutionGeneration
        resolveJob?.cancel()

        // 解析期间停止旧章节，避免用户连续切章时上一章仍在后台继续计时。
        player.pause()
        PlaybackHistoryStore.persist(player)
        broadcastChapterState(updatedQueue, resolving = true)
        resolveJob = serviceScope.launch {
            try {
                val audio = AudioUrlResolver.resolve(episode.link, updatedQueue.source)
                if (requestGeneration != resolutionGeneration) return@launch
                playResolved(updatedQueue, audio, startPositionMs)
                broadcastChapterState(updatedQueue, resolving = false)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (requestGeneration == resolutionGeneration) {
                    broadcastChapterState(
                        updatedQueue,
                        resolving = false,
                        error = exception.message ?: "音频地址解析失败",
                    )
                }
            }
        }
    }

    private fun playResolved(
        queue: PlaybackQueueStore.QueueContext,
        audio: ResolvedAudio,
        startPositionMs: Long,
    ) {
        val episode = queue.episodes[queue.currentIndex]
        // 切章必须先保存旧章节，再替换历史上下文，避免新章节 URL 写入上一章的末尾位置。
        PlaybackHistoryStore.persist(player)
        val requestHeaders = audio.headers.toMutableMap()
        if (audio.cookies.isNotBlank()) requestHeaders["Cookie"] = audio.cookies
        httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
        val item = MediaItem.Builder()
            .setUri(audio.url)
            // mediaId 使用稳定章节 URL，服务可据此阻止异步回调把相邻章节进度写串。
            .setMediaId(episode.link)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(episode.title)
                    .setArtist(queue.author)
                    .setArtworkUri(queue.cover.takeIf { it.isNotBlank() }?.let(Uri::parse))
                    .build(),
            )
            .build()
        player.setMediaItem(item, startPositionMs)
        // setMediaItem 会同步触发暂停回调；等旧上下文完成最后一次落盘后再绑定新章节。
        PlaybackHistoryStore.update(
            PlaybackHistoryStore.HistoryContext(
                title = queue.bookTitle,
                bookUrl = queue.bookUrl,
                episodeTitle = episode.title,
                episodeUrl = episode.link,
                cover = queue.cover,
                sourceCode = queue.source?.id.orEmpty(),
                sourceName = queue.source?.name.orEmpty(),
            ),
        )
        player.prepare()
        player.play()
    }

    private fun broadcastChapterState(
        queue: PlaybackQueueStore.QueueContext,
        resolving: Boolean,
        error: String? = null,
    ) {
        val updatedQueue = PlaybackQueueStore.updateState(queue.id, resolving, error) ?: queue
        mediaSession?.broadcastCustomCommand(
            PlaybackContract.chapterStateCommand,
            PlaybackContract.chapterStateArguments(
                queueId = updatedQueue.id,
                index = updatedQueue.currentIndex,
                resolving = resolving,
                error = error,
            ),
        )
    }

    /** 标准系统上一章/下一章命令在这里转为按需解析，不把临时媒体 URL 提前塞入队列。 */
    private inner class QueuePlayer(player: Player) : ForwardingPlayer(player) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .build()

        override fun isCommandAvailable(command: Int): Boolean {
            return command in CHAPTER_COMMANDS || super.isCommandAvailable(command)
        }

        override fun hasPrevious(): Boolean = hasPreviousMediaItem()
        override fun hasPreviousWindow(): Boolean = hasPreviousMediaItem()
        override fun hasPreviousMediaItem(): Boolean {
            val queue = PlaybackQueueStore.snapshot() ?: return false
            return queue.currentIndex > 0
        }

        override fun hasNext(): Boolean = hasNextMediaItem()
        override fun hasNextWindow(): Boolean = hasNextMediaItem()
        override fun hasNextMediaItem(): Boolean {
            val queue = PlaybackQueueStore.snapshot() ?: return false
            return queue.currentIndex < queue.episodes.lastIndex
        }

        override fun previous() = requestRelativeChapter(-1)
        override fun seekToPreviousWindow() = requestRelativeChapter(-1)
        override fun seekToPreviousMediaItem() = requestRelativeChapter(-1)
        override fun seekToPrevious() = requestRelativeChapter(-1)
        override fun next() = requestRelativeChapter(1)
        override fun seekToNextWindow() = requestRelativeChapter(1)
        override fun seekToNextMediaItem() = requestRelativeChapter(1)
        override fun seekToNext() = requestRelativeChapter(1)
    }

    companion object {
        private val CHAPTER_COMMANDS = setOf(
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )
    }
}
