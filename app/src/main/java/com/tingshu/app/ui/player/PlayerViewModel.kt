package com.tingshu.app.ui.player

import android.content.Context
import androidx.media3.datasource.HttpDataSource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingshu.app.App
import com.tingshu.app.core.player.PlayerManager
import com.tingshu.app.core.player.PlaybackQueueStore
import com.tingshu.app.data.db.History
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.source.SourceDefinition
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Activity 级播放状态，确保页面切换和 Compose 重组不会重复创建播放器。
 *
 * @author long
 */
class PlayerViewModel(private val playerManager: PlayerManager) : ViewModel() {

    private val _playlist = MutableStateFlow<List<Episode>>(emptyList())
    val playlist: StateFlow<List<Episode>> = _playlist.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _bookTitle = MutableStateFlow("")
    val bookTitle: StateFlow<String> = _bookTitle.asStateFlow()

    private val _cover = MutableStateFlow("")
    val cover: StateFlow<String> = _cover.asStateFlow()

    private val _author = MutableStateFlow("")
    val author: StateFlow<String> = _author.asStateFlow()

    private val _bookUrl = MutableStateFlow("")
    val bookUrl: StateFlow<String> = _bookUrl.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private var activeQueueId = ""

    init {
        PlaybackQueueStore.snapshot()?.let(::applyQueue)
        playerManager.setPlaybackListener(
            onReady = {
                _isPlaying.value = playerManager.isPlaying
                _error.value = null
            },
            onError = { playbackError ->
                _isPlaying.value = false
                val responseCode = generateSequence<Throwable>(playbackError) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()
                    ?.responseCode
                _error.value = responseCode?.let { "音频加载失败（HTTP $it）" }
                    ?: "音频加载失败，请重试"
            },
            onConnectionError = {
                _isPlaying.value = false
                _isResolving.value = false
                _error.value = "后台播放服务连接失败，请重启应用"
            },
            onChapterState = { state ->
                if (state.queueId == activeQueueId) {
                    if (state.index in _playlist.value.indices) _currentIndex.value = state.index
                    _isResolving.value = state.resolving
                    _error.value = state.error
                    if (state.resolving || state.error != null) _isPlaying.value = false
                }
            },
        )
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                _isPlaying.value = playerManager.isPlaying
                _position.value = playerManager.currentPosition.coerceAtLeast(0L)
                _duration.value = playerManager.duration.coerceAtLeast(0L)
            }
        }
    }

    fun playList(
        episodes: List<Episode>,
        bookTitle: String,
        source: SourceDefinition?,
        startIndex: Int = 0,
        cover: String = "",
        author: String = "",
        bookUrl: String = "",
        startPositionMs: Long = 0L,
        episodePageUrls: List<String> = emptyList(),
        currentPageIndex: Int = 0,
    ) {
        val queue = PlaybackQueueStore.install(
            episodes = episodes,
            bookTitle = bookTitle,
            source = source,
            cover = cover,
            author = author,
            bookUrl = bookUrl,
            currentIndex = startIndex,
            episodePageUrls = episodePageUrls,
            currentPageIndex = currentPageIndex,
        )
        applyQueue(queue)
        _isResolving.value = true
        _error.value = null
        playerManager.playQueue(queue.id, queue.currentIndex, startPositionMs)
    }

    fun playEpisode(index: Int, startPositionMs: Long = 0L) {
        val queue = PlaybackQueueStore.get(activeQueueId) ?: return
        if (index !in queue.episodes.indices) return
        _error.value = null
        _isResolving.value = true
        playerManager.playQueue(activeQueueId, index, startPositionMs)
    }

    fun pause() {
        playerManager.pause()
        _isPlaying.value = false
    }

    fun resume() {
        playerManager.resume()
        _isPlaying.value = true
    }

    fun retryCurrent() {
        playEpisode(_currentIndex.value)
    }

    fun seekTo(position: Long) = playerManager.seekTo(position)

    fun seekBy(offsetMs: Long) = playerManager.seekBy(offsetMs)

    fun setSpeed(speed: Float) = playerManager.setSpeed(speed)

    fun next() = playerManager.next()

    fun previous() = playerManager.previous()

    /** 从历史记录重建书源和目录，并定位到原章节的保存进度。 */
    fun resumeHistory(history: History) {
        _error.value = null
        _isResolving.value = true
        viewModelScope.launch {
            try {
                val repository = App.instance.sourceRepository
                val detail = repository.fetchCompleteDetail(
                    Book(
                        title = history.title,
                        cover = history.cover,
                        detailUrl = history.bookUrl,
                        sourceCode = history.sourceCode,
                        sourceName = history.sourceName,
                    ),
                )
                val episodeIndex = detail.episodes.indexOfFirst { it.link == history.episodeUrl }
                if (episodeIndex < 0) throw IllegalStateException("原播放章节已不在当前目录中")
                playList(
                    episodes = detail.episodes,
                    bookTitle = detail.title,
                    source = detail.source,
                    startIndex = episodeIndex,
                    cover = detail.cover,
                    author = detail.author,
                    bookUrl = detail.detailUrl,
                    // 已听完的章节从头开始，避免恢复到结尾后立刻跳章或停在 ENDED。
                    startPositionMs = if (
                        history.duration > 0L && history.position >= history.duration - 2_000L
                    ) 0L else history.position,
                )
            } catch (exception: Exception) {
                _error.value = exception.message ?: "恢复播放失败"
                _isResolving.value = false
            }
        }
    }

    /** 详情页后台补齐分页时扩展当前书的队列，并按章节链接保留正在播放的索引。 */
    fun updatePlaylist(episodes: List<Episode>, bookUrl: String) {
        if (_bookUrl.value != bookUrl || episodes.isEmpty()) return
        PlaybackQueueStore.updateEpisodes(activeQueueId, episodes)?.let(::applyQueue)
    }

    override fun onCleared() {
        playerManager.release()
        super.onCleared()
    }

    private fun applyQueue(queue: PlaybackQueueStore.QueueContext) {
        activeQueueId = queue.id
        _playlist.value = queue.episodes
        _currentIndex.value = queue.currentIndex
        _bookTitle.value = queue.bookTitle
        _cover.value = queue.cover
        _author.value = queue.author
        _bookUrl.value = queue.bookUrl
        _isResolving.value = queue.resolving
        _error.value = queue.error
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PlayerViewModel(PlayerManager(context.applicationContext)) as T
                }
            }
    }
}
