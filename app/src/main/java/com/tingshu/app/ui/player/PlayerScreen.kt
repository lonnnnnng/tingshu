package com.tingshu.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tingshu.app.ui.theme.TingshuOrange

private val PlayerText = Color(0xFFE7E3DD)

/** @author long */
@Composable
fun PlayerScreen(navController: NavHostController, vm: PlayerViewModel) {
    val playlist by vm.playlist.collectAsState()
    val bookTitle by vm.bookTitle.collectAsState()
    val cover by vm.cover.collectAsState()
    val author by vm.author.collectAsState()
    val bookUrl by vm.bookUrl.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val position by vm.position.collectAsState()
    val duration by vm.duration.collectAsState()
    val currentIndex by vm.currentIndex.collectAsState()
    val isResolving by vm.isResolving.collectAsState()
    val error by vm.error.collectAsState()
    val currentTitle = playlist.getOrNull(currentIndex)?.title ?: "正在播放"
    var speed by remember { mutableFloatStateOf(1f) }

    Box(Modifier.fillMaxSize().background(Color(0xFF87551F))) {
        if (cover.isNotBlank()) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alpha = 0.14f,
            )
        }
        Box(Modifier.fillMaxSize().background(Color(0x5C3F250D)))
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).statusBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = navController::popBackStack, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {}, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Default.Link, "打开原网页", tint = Color.White)
                }
            }
            AsyncImage(
                model = cover,
                contentDescription = bookTitle,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp).size(210.dp)
                    .clip(RoundedCornerShape(9.dp)).background(Color(0x33FFFFFF)),
                contentScale = ContentScale.Crop,
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 35.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(currentTitle, color = PlayerText, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "作者&主播：${author.ifBlank { "未知" }}",
                        color = PlayerText,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Box(
                    Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(0x22FFFFFF)).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("收藏", color = PlayerText, fontSize = 14.sp) }
            }
            Row(Modifier.fillMaxWidth().height(76.dp).padding(top = 15.dp)) {
                PlayerTool(Icons.Default.Folder, "缓存 [ 关 ]", Modifier.weight(1f))
                PlayerTool(Icons.Default.FastForward, "跳过头尾", Modifier.weight(1f))
                PlayerTool(Icons.Default.Alarm, "定时", Modifier.weight(1f))
                PlayerTool(Icons.Default.Speed, "语速", Modifier.weight(1f)) {
                    speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
                    vm.setSpeed(speed)
                }
                PlayerTool(Icons.Default.FormatListBulleted, "${playlist.size}章", Modifier.weight(1f))
            }
            val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
            Slider(
                value = progress,
                onValueChange = { if (duration > 0) vm.seekTo((it * duration).toLong()) },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 5.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color(0x99FFFFFF),
                    inactiveTrackColor = Color(0x33FFFFFF),
                ),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
                Text(formatTime(position), color = PlayerText, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(duration), color = PlayerText, fontSize = 12.sp)
            }
            error?.let {
                Text(it, color = Color(0xFFFFD6D0), fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                PlayerControl(Icons.Default.FastRewind, "后退10秒") { vm.seekBy(-10_000) }
                PlayerControl(Icons.Default.SkipPrevious, "上一章", vm::previous)
                Box(
                    Modifier.size(75.dp).clip(CircleShape).background(Color(0xDDE7E7E7)).clickable {
                        if (!isResolving) {
                            when {
                                isPlaying -> vm.pause()
                                error != null -> vm.retryCurrent()
                                else -> vm.resume()
                            }
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isResolving) CircularProgressIndicator(color = TingshuOrange, modifier = Modifier.size(45.dp))
                    else Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (isPlaying) "暂停" else "播放",
                        tint = Color(0xFF87551F),
                        modifier = Modifier.size(45.dp),
                    )
                }
                PlayerControl(Icons.Default.SkipNext, "下一章", vm::next)
                PlayerControl(Icons.Default.FastForward, "前进10秒") { vm.seekBy(10_000) }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(45.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color(0x20FFFFFF)).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("《 $bookTitle 》", color = PlayerText, fontSize = 14.sp, maxLines = 1)
                Text(bookUrl, color = PlayerText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp))
            }
        }
    }
}

@Composable
private fun PlayerTool(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit = {},
) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = PlayerText, modifier = Modifier.size(25.dp))
        Text(label, color = PlayerText, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp), maxLines = 1)
    }
}

@Composable
private fun PlayerControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(50.dp)) {
        Icon(icon, label, tint = PlayerText, modifier = Modifier.size(30.dp))
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000
    val hours = totalSeconds / 3_600
    val minutes = totalSeconds % 3_600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
