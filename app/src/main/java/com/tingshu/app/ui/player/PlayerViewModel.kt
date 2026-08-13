package com.tingshu.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingshu.app.core.player.PlayerManager
import com.tingshu.app.data.model.Episode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 全局播放状态（跨页面共享） */
class PlayerViewModel(private val playerManager: PlayerManager) : ViewModel() {

    private val _playlist = MutableStateFlow<List<Episode>>(emptyList())
    val playlist: StateFlow<List<Episode>> = _playlist.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _bookTitle = MutableStateFlow("")
    val bookTitle: StateFlow<String> = _bookTitle.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    init {
        viewModelScope.launch {
            // 简单轮询进度（可用 Listener 优化，这里用协程循环）
            while (true) {
                kotlinx.coroutines.delay(1000)
                _isPlaying.value = playerManager.isPlaying
                _position.value = playerManager.currentPosition
                _duration.value = playerManager.duration
            }
        }
    }

    fun playList(episodes: List<Episode>, bookTitle: String, startIndex: Int = 0) {
        _playlist.value = episodes
        _bookTitle.value = bookTitle
        _currentIndex.value = startIndex
        val urls = episodes.map { resolveAudioUrl(it.link) }
        playerManager.playList(urls, episodes.map { it.title }, startIndex)
        _isPlaying.value = true
    }

    /** 异步解析章节为音频 URL（在 IO 线程） */
    private val urlCache = mutableMapOf<String, String>()

    fun playEpisode(index: Int) {
        val list = _playlist.value
        if (index in list.indices) {
            _currentIndex.value = index
            playerManager.play(resolveAudioUrl(list[index].link), list[index].title)
            _isPlaying.value = true
        }
    }

    fun pause() {
        playerManager.pause()
        _isPlaying.value = false
    }

    fun resume() {
        playerManager.resume()
        _isPlaying.value = true
    }

    fun seekTo(pos: Long) = playerManager.seekTo(pos)
    fun setSpeed(speed: Float) = playerManager.setSpeed(speed)
    fun next() {
        val idx = (_currentIndex.value + 1).coerceAtMost(_playlist.value.size - 1)
        playEpisode(idx)
    }
    fun previous() {
        val idx = (_currentIndex.value - 1).coerceAtLeast(0)
        playEpisode(idx)
    }

    override fun onCleared() {
        playerManager.release()
        super.onCleared()
    }

    /** 章节链接转音频 URL：走音频解析器（麒麟等站需解析 player 页） */
    private fun resolveAudioUrl(link: String): String {
        android.util.Log.d("TingShu", "resolveAudioUrl called link=$link")
        urlCache[link]?.let { return it }
        var resolved = link
        try {
            val source = _playlist.value.firstOrNull()?.let { null } ?: null
            // 用当前书源解析
            resolved = runBlockingIO { com.tingshu.app.core.source.AudioUrlResolver.resolve(link, null) }
        } catch (e: Exception) {
            resolved = link
        }
        urlCache[link] = resolved
        return resolved
    }

    private fun <T> runBlockingIO(block: suspend () -> T): T {
        return kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { block() }
    }
}

// 简单单例工厂
object PlayerViewModelHolder {
    @Volatile
    private var vm: PlayerViewModel? = null
    fun get(manager: PlayerManager): PlayerViewModel {
        return vm ?: synchronized(this) {
            vm ?: PlayerViewModel(manager).also { vm = it }
        }
    }
}
