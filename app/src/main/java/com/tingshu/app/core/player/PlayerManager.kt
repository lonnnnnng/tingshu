package com.tingshu.app.core.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** 音频播放器管理（基于 Media3/ExoPlayer） */
class PlayerManager(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context).build()

    init {
        player.playWhenReady = true
    }

    /** 播放单个音频 URL */
    fun play(url: String, title: String = "") {
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaId(url)
            .build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
    }

    /** 播放列表中的指定索引 */
    fun playList(urls: List<String>, titles: List<String>, startIndex: Int) {
        val items = urls.mapIndexed { i, url ->
            MediaItem.Builder().setUri(url).setMediaId(url).build()
        }
        player.setMediaItems(items, startIndex, 0L)
        player.prepare()
        player.play()
    }

    fun pause() = player.pause()
    fun resume() = player.play()
    fun seekTo(pos: Long) = player.seekTo(pos)
    fun next() = player.seekToNextMediaItem()
    fun previous() = player.seekToPreviousMediaItem()
    fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)
    fun release() = player.release()

    val isPlaying: Boolean get() = player.isPlaying
    val currentPosition: Long get() = player.currentPosition
    val duration: Long get() = player.duration
    val currentTitle: String? get() = player.currentMediaItem?.mediaId
}
