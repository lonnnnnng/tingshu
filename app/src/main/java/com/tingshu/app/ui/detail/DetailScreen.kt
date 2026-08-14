package com.tingshu.app.ui.detail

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tingshu.app.App
import com.tingshu.app.data.db.AppDatabase
import com.tingshu.app.data.db.ShelfBook
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.ui.navigation.NavState
import com.tingshu.app.ui.player.PlayerViewModel
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuPillBackground
import com.tingshu.app.ui.theme.TingshuText
import com.tingshu.app.ui.theme.TingshuTextPrimary
import com.tingshu.app.ui.theme.TingshuTextSecondary
import kotlinx.coroutines.launch

/** @author long */
@Composable
fun DetailScreen(navController: NavHostController, playerViewModel: PlayerViewModel) {
    val scope = rememberCoroutineScope()
    val book = NavState.selectedBook
    val repository = remember { App.instance.sourceRepository }
    val cached = book?.detailUrl?.let(NavState::detailSnapshot)
    var detail by remember(book?.detailUrl) { mutableStateOf(cached?.detail) }
    var loading by remember(book?.detailUrl) { mutableStateOf(cached == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var onShelf by remember { mutableStateOf(false) }
    var loadingMoreEpisodes by remember { mutableStateOf(false) }
    var selectedEpisodePage by remember(book?.detailUrl) { mutableStateOf(cached?.selectedPage ?: 0) }
    val episodePageCache = remember(book?.detailUrl) {
        cached?.episodePages?.toMutableMap() ?: mutableMapOf()
    }

    Column(Modifier.fillMaxSize().background(Color.White)) {
        DetailTopBar(
            onBack = navController::popBackStack,
            onSearch = { navController.navigate("search") },
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                loading -> CircularProgressIndicator(
                    color = TingshuOrange,
                    modifier = Modifier.align(Alignment.Center),
                )
                error != null -> Text(
                    error.orEmpty(),
                    color = Color(0xFFD32F2F),
                    modifier = Modifier.align(Alignment.Center).padding(20.dp),
                )
                detail != null -> DetailContent(
                    detail = detail!!,
                    loadingMoreEpisodes = loadingMoreEpisodes,
                    selectedPage = selectedEpisodePage,
                    onSelectPage = { page ->
                        if (page == selectedEpisodePage || loadingMoreEpisodes) return@DetailContent
                        val current = detail ?: return@DetailContent
                        loadingMoreEpisodes = true
                        scope.launch {
                            try {
                                val pageEpisodes = episodePageCache[page]
                                    ?: repository.fetchEpisodePage(current, page).also { episodePageCache[page] = it }
                                detail = current.copy(episodes = pageEpisodes)
                                selectedEpisodePage = page
                                NavState.saveDetail(current.detailUrl, detail!!, page, episodePageCache)
                                error = null
                            } catch (exception: Exception) {
                                error = exception.message ?: "目录分页加载失败"
                            } finally {
                                loadingMoreEpisodes = false
                            }
                        }
                    },
                    onPlayEpisode = { index ->
                        playerViewModel.playList(
                            episodes = detail!!.episodes,
                            bookTitle = detail!!.title,
                            source = detail!!.source,
                            startIndex = index,
                            cover = detail!!.cover,
                            author = detail!!.author,
                            bookUrl = detail!!.detailUrl,
                            episodePageUrls = detail!!.episodePageUrls,
                            currentPageIndex = selectedEpisodePage,
                        )
                        navController.navigate("player")
                    },
                )
            }
        }
        detail?.let { current ->
            DetailBottomActions(
                onShelf = onShelf,
                canPlay = current.episodes.isNotEmpty(),
                onShelfClick = {
                    scope.launch {
                        if (onShelf) {
                            AppDatabase.get().shelfDao().removeBook(current.detailUrl)
                        } else {
                            AppDatabase.get().shelfDao().addBook(
                                ShelfBook(
                                    url = current.detailUrl,
                                    title = current.title,
                                    author = current.author,
                                    cover = current.cover,
                                    desc = current.desc,
                                    sourceCode = current.source?.id ?: book?.sourceCode.orEmpty(),
                                    sourceName = current.source?.name.orEmpty(),
                                ),
                            )
                        }
                        onShelf = !onShelf
                    }
                },
                onPlay = {
                    playerViewModel.playList(
                        episodes = current.episodes,
                        bookTitle = current.title,
                        source = current.source,
                        cover = current.cover,
                        author = current.author,
                        bookUrl = current.detailUrl,
                        episodePageUrls = current.episodePageUrls,
                        currentPageIndex = selectedEpisodePage,
                    )
                    navController.navigate("player")
                },
            )
        }
    }

    LaunchedEffect(book?.detailUrl) {
        if (book == null) {
            error = "未找到书籍信息"
            loading = false
            return@LaunchedEffect
        }
        if (cached != null) {
            onShelf = AppDatabase.get().shelfDao().isOnShelf(book.detailUrl) > 0
            loading = false
            return@LaunchedEffect
        }
        try {
            val initialDetail = repository.fetchDetail(book)
            detail = initialDetail
            episodePageCache[0] = initialDetail.episodes
            selectedEpisodePage = 0
            NavState.saveDetail(book.detailUrl, initialDetail, 0, episodePageCache)
            onShelf = AppDatabase.get().shelfDao().isOnShelf(book.detailUrl) > 0
            loading = false
        } catch (exception: Exception) {
            error = exception.message ?: "加载失败"
        } finally {
            loading = false
            loadingMoreEpisodes = false
        }
    }
}

@Composable
private fun DetailTopBar(onBack: () -> Unit, onSearch: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(50.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = TingshuTextPrimary)
        }
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier.padding(end = 15.dp).height(30.dp).clip(RoundedCornerShape(4.dp))
                .background(Color.White).clickable(onClick = onSearch).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, tint = TingshuText, modifier = Modifier.size(17.dp))
            Text("换源搜", color = TingshuText, fontSize = 12.sp, modifier = Modifier.padding(start = 3.dp))
        }
    }
}

@Composable
private fun DetailContent(
    detail: BookDetail,
    loadingMoreEpisodes: Boolean,
    selectedPage: Int,
    onSelectPage: (Int) -> Unit,
    onPlayEpisode: (Int) -> Unit,
) {
    var descending by remember { mutableStateOf(false) }
    var descExpanded by remember(detail.detailUrl) { mutableStateOf(false) }
    var showPageDialog by remember { mutableStateOf(false) }
    val pageSize = 30
    val pageCount = detail.episodePageUrls.size + 1
    val indexedEpisodes = detail.episodes.mapIndexed { index, episode -> index to episode }
    val pageEpisodes = indexedEpisodes.let { if (descending) it.reversed() else it }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                AsyncImage(
                    model = detail.cover,
                    contentDescription = detail.title,
                    modifier = Modifier.size(width = 94.dp, height = 126.dp).clip(RoundedCornerShape(2.dp))
                        .background(TingshuPillBackground),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f).padding(start = 14.dp, top = 3.dp)) {
                    Text(detail.title, color = TingshuTextPrimary, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(
                            "作者：${detail.author.ifBlank { "未知" }}",
                            if (loadingMoreEpisodes) {
                                "正在加载第 ${selectedPage + 1} 页"
                            } else {
                                "第 ${selectedPage + 1} / $pageCount 页 · 本页 ${detail.episodes.size} 集"
                            },
                        ).joinToString("  "),
                        color = TingshuTextSecondary,
                        fontSize = 13.sp,
                        maxLines = 2,
                        modifier = Modifier.padding(top = 18.dp),
                    )
                    Text(detail.detailUrl, color = TingshuTextSecondary, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 10.dp))
                }
            }
            SectionHeader("简介", Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            Text(
                detail.desc.ifBlank { "暂无简介" },
                color = TingshuText,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                maxLines = if (descExpanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                // 长简介默认折叠，避免把目录入口推离首屏；点击正文即可按需阅读全文。
                modifier = Modifier.fillMaxWidth().clickable { descExpanded = !descExpanded }
                    .padding(horizontal = 24.dp, vertical = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader("目录", Modifier.weight(1f))
                if (pageCount > 1) {
                    MiniAction("显示更多分页集", Icons.Default.EditNote) { showPageDialog = true }
                }
                MiniAction(if (descending) "正序" else "倒序", Icons.Default.Sort) { descending = !descending }
            }
        }
        itemsIndexed(pageEpisodes, key = { _, pair -> pair.second.link.ifBlank { pair.second.title } }) { _, pair ->
            Row(
                Modifier.fillMaxWidth().height(48.dp).clickable { onPlayEpisode(pair.first) }.padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val globalIndex = selectedPage * pageSize + pair.first + 1
                Text(globalIndex.toString(), color = TingshuTextSecondary, fontSize = 13.sp, modifier = Modifier.size(width = 36.dp, height = 20.dp))
                Text(pair.second.title, color = if (pair.first == 0) TingshuOrange else TingshuTextPrimary, fontSize = 16.sp, maxLines = 1)
            }
        }
    }

    if (showPageDialog) {
        AlertDialog(
            onDismissRequest = { showPageDialog = false },
            confirmButton = {},
            text = {
                LazyColumn(Modifier.fillMaxWidth().height(520.dp)) {
                    items(pageCount) { page ->
                        val start = page * pageSize + 1
                        val end = (page + 1) * pageSize
                        Text(
                            "第 $start - $end 集",
                            color = TingshuTextPrimary,
                            fontSize = 17.sp,
                            modifier = Modifier.fillMaxWidth().clickable {
                                onSelectPage(page)
                                showPageDialog = false
                            }.padding(vertical = 17.dp),
                        )
                    }
                }
            },
            containerColor = Color.White,
            shape = RoundedCornerShape(2.dp),
        )
    }
}

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, color = TingshuTextPrimary, fontSize = 18.sp)
        Box(Modifier.padding(start = 9.dp, top = 3.dp).size(width = 13.dp, height = 2.dp).background(TingshuOrange))
    }
}

@Composable
private fun MiniAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.padding(start = 10.dp).height(28.dp).clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFF7F7FA)).clickable(onClick = onClick).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (label.contains("分页")) Color(0xFFFF6E40) else TingshuText, modifier = Modifier.size(15.dp))
        Text(label, color = if (label.contains("分页")) Color(0xFFFF6E40) else TingshuText, fontSize = 11.sp, modifier = Modifier.padding(start = 3.dp))
    }
}

@Composable
private fun DetailBottomActions(
    onShelf: Boolean,
    canPlay: Boolean,
    onShelfClick: () -> Unit,
    onPlay: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 25.dp, vertical = 10.dp)) {
        DetailActionButton(if (onShelf) "移出书架" else "加入书架", Color(0xFFF3F3F3), Modifier.weight(1f), onShelfClick)
        Spacer(Modifier.size(20.dp))
        DetailActionButton("立即播放", Color(0xFFFFC107), Modifier.weight(1f), if (canPlay) onPlay else ({}))
    }
}

@Composable
private fun DetailActionButton(label: String, background: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = TingshuTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
