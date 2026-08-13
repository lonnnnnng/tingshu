package com.tingshu.app.ui.player

import android.content.Context
import androidx.media3.datasource.HttpDataSource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingshu.app.App
import com.tingshu.app.core.player.PlayerManager
import com.tingshu.app.core.source.AudioUrlResolver
import com.tingshu.app.data.db.AppDatabase
import com.tingshu.app.data.db.History
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.model.ResolvedAudio
import com.tingshu.app.data.model.WebSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    private var source: WebSource? = null
    private val urlCache = mutableMapOf<String, ResolvedAudio>()
    private var lastHistoryWriteAt = 0L
    private var lastHistorySequence = 0L
    private var resolveJob: Job? = null
    private var resolutionGeneration = 0L

    init {
        playerManager.setPlaybackListener(
            onReady = {
                _isPlaying.value = playerManager.isPlaying
                _error.value = null
            },
            onEnded = {
                if (_currentIndex.value < _playlist.value.lastIndex) next()
            },
            onError = { playbackError ->
                _isPlaying.value = false
                urlCache.remove(_playlist.value.getOrNull(_currentIndex.value)?.link)
                val responseCode = generateSequence<Throwable>(playbackError) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()
                    ?.responseCode
                _error.value = responseCode?.let { "音频加载失败（HTTP $it）" }
                    ?: "音频加载失败，请重试"
            },
        )
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                _isPlaying.value = playerManager.isPlaying
                _position.value = playerManager.currentPosition.coerceAtLeast(0L)
                _duration.value = playerManager.duration.coerceAtLeast(0L)
                if (_duration.value > 0L && System.currentTimeMillis() - lastHistoryWriteAt >= 5_000L) {
                    persistHistory()
                }
            }
        }
    }

    fun playList(
        episodes: List<Episode>,
        bookTitle: String,
        source: WebSource?,
        startIndex: Int = 0,
        cover: String = "",
        author: String = "",
        bookUrl: String = "",
        startPositionMs: Long = 0L,
    ) {
        persistHistory()
        _playlist.value = episodes
        _bookTitle.value = bookTitle
        _cover.value = cover
        _author.value = author
        _bookUrl.value = bookUrl
        this.source = source
        playEpisode(startIndex, startPositionMs, persistCurrent = false)
    }

    fun playEpisode(index: Int, startPositionMs: Long = 0L, persistCurrent: Boolean = true) {
        if (persistCurrent) persistHistory()
        val episode = _playlist.value.getOrNull(index) ?: return
        _currentIndex.value = index
        _error.value = null
        _isResolving.value = true
        resolveJob?.cancel()
        val requestGeneration = ++resolutionGeneration

        // 只解析用户当前要播放的一集，避免几百集目录在点击后串行阻塞界面。
        resolveJob = viewModelScope.launch {
            try {
                val resolvedAudio = urlCache[episode.link]
                    ?: AudioUrlResolver.resolve(episode.link, source).also {
                        urlCache[episode.link] = it
                    }
                playerManager.play(resolvedAudio, episode.title, startPositionMs)
                // 真正进入 STATE_READY 后才标记播放，避免解析成功掩盖媒体服务 4xx/TLS 错误。
                _isPlaying.value = false
            } catch (exception: Exception) {
                if (requestGeneration == resolutionGeneration) {
                    _isPlaying.value = false
                    _error.value = exception.message ?: "音频地址解析失败"
                }
            } finally {
                // 快速切集时，旧请求的 finally 不能关闭新章节仍在显示的解析状态。
                if (requestGeneration == resolutionGeneration) _isResolving.value = false
            }
        }
    }

    fun pause() {
        playerManager.pause()
        _isPlaying.value = false
        persistHistory()
    }

    fun resume() {
        playerManager.resume()
        _isPlaying.value = true
    }

    fun retryCurrent() {
        playEpisode(_currentIndex.value, persistCurrent = false)
    }

    fun seekTo(position: Long) = playerManager.seekTo(position)

    fun seekBy(offsetMs: Long) = playerManager.seekBy(offsetMs)

    fun setSpeed(speed: Float) = playerManager.setSpeed(speed)

    fun next() = playEpisode((_currentIndex.value + 1).coerceAtMost(_playlist.value.lastIndex))

    fun previous() = playEpisode((_currentIndex.value - 1).coerceAtLeast(0))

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
                    startPositionMs = history.position,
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
        val currentLink = _playlist.value.getOrNull(_currentIndex.value)?.link
        _playlist.value = episodes
        currentLink?.let { link ->
            episodes.indexOfFirst { it.link == link }.takeIf { it >= 0 }?.let { _currentIndex.value = it }
        }
    }

    private fun persistHistory() {
        val episode = _playlist.value.getOrNull(_currentIndex.value) ?: return
        val detailUrl = _bookUrl.value.takeIf { it.isNotBlank() } ?: return
        val durationMs = playerManager.duration.coerceAtLeast(0L)
        if (durationMs <= 0L) return
        val now = System.currentTimeMillis()
        // 毫秒时钟可能在同一帧重复，严格递增序号保证 Room 能判定快照的新旧顺序。
        val historySequence = maxOf(now, lastHistorySequence + 1).also { lastHistorySequence = it }
        val title = _bookTitle.value
        val cover = _cover.value
        val sourceCode = source?.code.orEmpty()
        val sourceName = source?.name.orEmpty()
        val positionMs = playerManager.currentPosition.coerceAtLeast(0L)
        lastHistoryWriteAt = now
        viewModelScope.launch(Dispatchers.IO) {
            AppDatabase.get().historyDao().saveProgress(
                url = episode.link,
                title = title,
                bookUrl = detailUrl,
                episodeTitle = episode.title,
                episodeUrl = episode.link,
                cover = cover,
                sourceCode = sourceCode,
                sourceName = sourceName,
                position = positionMs,
                duration = durationMs,
                updatedTime = historySequence,
            )
        }
    }

    override fun onCleared() {
        resolveJob?.cancel()
        playerManager.release()
        super.onCleared()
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
