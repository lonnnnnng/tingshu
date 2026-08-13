package com.tingshu.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tingshu.app.core.player.PlayerManager
import com.tingshu.app.core.source.WebSourceService
import com.tingshu.app.data.db.AppDatabase
import com.tingshu.app.data.db.ShelfBook
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.ui.navigation.NavState
import com.tingshu.app.ui.player.PlayerViewModelHolder
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(url: String, navController: NavHostController) {
    val scope = rememberCoroutineScope()
    val book = NavState.selectedBook
    val service = remember { WebSourceService() }
    var detail by remember { mutableStateOf<BookDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var onShelf by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(book?.title ?: "详情") }) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(modifier = Modifier.padding(40.dp))
                }
                error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                detail != null -> DetailContent(
                    detail = detail!!,
                    onShelf = onShelf,
                    onAddShelf = {
                        scope.launch {
                            AppDatabase.get().shelfDao().addBook(
                                ShelfBook(
                                    url = detail!!.detailUrl,
                                    title = detail!!.title,
                                    author = detail!!.author,
                                    cover = detail!!.cover,
                                    desc = detail!!.desc,
                                    sourceName = detail!!.source?.name ?: "",
                                )
                            )
                            onShelf = true
                        }
                    },
                    onRemoveShelf = {
                        scope.launch {
                            AppDatabase.get().shelfDao().removeBook(detail!!.detailUrl)
                            onShelf = false
                        }
                    },
                    onPlayAll = {
                        if (detail!!.episodes.isNotEmpty()) {
                            PlayerViewModelHolder.get(PlayerManager(com.tingshu.app.App.instance))
                                .playList(detail!!.episodes, detail!!.title)
                            navController.navigate("player")
                        }
                    }
                )
            }
        }
    }

    // 加载详情
    androidx.compose.runtime.LaunchedEffect(book?.detailUrl) {
        if (detail == null && book != null) {
            try {
                detail = service.fetchDetail(book)
                onShelf = AppDatabase.get().shelfDao().isOnShelf(book.detailUrl) > 0
            } catch (e: Exception) {
                error = e.message ?: "加载失败"
            } finally {
                loading = false
            }
        }
    }
}

@Composable
private fun DetailContent(
    detail: BookDetail,
    onShelf: Boolean,
    onAddShelf: () -> Unit,
    onRemoveShelf: () -> Unit,
    onPlayAll: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(detail.title, style = MaterialTheme.typography.headlineSmall)
            if (detail.author.isNotBlank()) {
                Text(detail.author, style = MaterialTheme.typography.bodyMedium)
            }
            if (detail.desc.isNotBlank()) {
                Text(
                    detail.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPlayAll, enabled = detail.episodes.isNotEmpty()) {
                    Text("开始播放")
                }
                if (onShelf) {
                    OutlinedButton(onClick = onRemoveShelf) { Text("移出书架") }
                } else {
                    OutlinedButton(onClick = onAddShelf) { Text("加入书架") }
                }
            }
            Text("共 ${detail.episodes.size} 集", style = MaterialTheme.typography.labelMedium)
        }
        items(detail.episodes) { ep ->
            Card(onClick = onPlayAll, modifier = Modifier.fillMaxWidth()) {
                Text(
                    ep.title,
                    modifier = Modifier.padding(12.dp),
                    maxLines = 1
                )
            }
        }
    }
}
