package com.tingshu.app.core.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingshu.app.data.model.ResolvedAudio

/** 音频播放器管理（基于 Media3/ExoPlayer） */
class PlayerManager(context: Context) {

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
    private val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        .build()

    init {
        player.playWhenReady = true
    }

    fun setPlaybackListener(
        onReady: () -> Unit,
        onEnded: () -> Unit,
        onError: (PlaybackException) -> Unit,
    ) {
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    androidx.media3.common.Player.STATE_READY -> onReady()
                    androidx.media3.common.Player.STATE_ENDED -> onEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                onError(error)
            }
        })
    }

    /** 播放解析后的媒体请求，防盗链 Header 与 Cookie 必须和 URL 同步更新。 */
    fun play(audio: ResolvedAudio, title: String = "", startPositionMs: Long = 0L) {
        val requestHeaders = audio.headers.toMutableMap()
        if (audio.cookies.isNotBlank()) requestHeaders["Cookie"] = audio.cookies
        httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
        val item = MediaItem.Builder()
            .setUri(audio.url)
            .setMediaId(audio.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        player.setMediaItem(item)
        if (startPositionMs > 0L) player.seekTo(startPositionMs)
        player.prepare()
        player.play()
    }

    fun pause() = player.pause()
    fun resume() = player.play()
    fun seekTo(pos: Long) = player.seekTo(pos)
    fun seekBy(offsetMs: Long) = player.seekTo((player.currentPosition + offsetMs).coerceAtLeast(0L))
    fun next() = player.seekToNextMediaItem()
    fun previous() = player.seekToPreviousMediaItem()
    fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)
    fun release() = player.release()

    val isPlaying: Boolean get() = player.isPlaying
    val currentPosition: Long get() = player.currentPosition
    val duration: Long get() = player.duration
    val currentTitle: String? get() = player.currentMediaItem?.mediaMetadata?.title?.toString()
}
