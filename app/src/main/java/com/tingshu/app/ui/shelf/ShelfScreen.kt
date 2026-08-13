package com.tingshu.app.ui.shelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tingshu.app.data.db.AppDatabase
import com.tingshu.app.data.db.History
import com.tingshu.app.data.db.ShelfBook
import com.tingshu.app.data.model.Book
import com.tingshu.app.ui.navigation.NavState
import com.tingshu.app.ui.player.PlayerViewModel
import com.tingshu.app.ui.theme.TingshuDivider
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuTextDisabled
import com.tingshu.app.ui.theme.TingshuTextPrimary
import kotlinx.coroutines.launch

/** @author long */
@Composable
fun ShelfScreen(navController: NavHostController, playerViewModel: PlayerViewModel) {
    val database = AppDatabase.get()
    val books by database.shelfDao().observeShelf().collectAsState(initial = emptyList())
    val history by database.historyDao().observeHistory().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().background(Color.White)) {
        ShelfHeader(
            selectedTab = selectedTab,
            onTabSelected = { selectedTab = it },
            onSearch = { navController.navigate("search") },
            onDelete = {
                scope.launch {
                    if (selectedTab == 1) database.historyDao().clear()
                }
            },
        )
        if (selectedTab == 0) {
            ShelfGrid(books = books, onAdd = { navController.navigate("discovery") }) { book ->
                NavState.selectBook(
                    Book(
                        title = book.title,
                        author = book.author,
                        cover = book.cover,
                        desc = book.desc,
                        detailUrl = book.url,
                        sourceCode = book.sourceCode,
                        sourceName = book.sourceName,
                    ),
                )
                navController.navigate("detail")
            }
        } else {
            HistoryList(history) { item ->
                playerViewModel.resumeHistory(item)
                navController.navigate("player")
            }
        }
    }
}

@Composable
private fun ShelfHeader(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onSearch: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("书架", "历史").forEachIndexed { index, title ->
                Column(
                    modifier = Modifier.height(50.dp).clickable { onTabSelected(index) }.padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        title,
                        color = if (selectedTab == index) TingshuTextPrimary else TingshuTextDisabled,
                        fontSize = if (selectedTab == index) 19.sp else 18.sp,
                        fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                    )
                    Box(
                        Modifier.padding(top = 6.dp).size(width = 17.dp, height = 2.dp)
                            .background(if (selectedTab == index) TingshuOrange else Color.Transparent),
                    )
                }
            }
        }
        IconButton(onClick = onSearch, modifier = Modifier.size(45.dp, 38.dp)) {
            Icon(Icons.Default.Search, "搜索", tint = TingshuTextPrimary, modifier = Modifier.size(27.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.padding(end = 13.dp).size(45.dp, 38.dp)) {
            Icon(Icons.Default.DeleteOutline, if (selectedTab == 0) "管理书架" else "清空历史", tint = TingshuTextPrimary, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun ShelfGrid(books: List<ShelfBook>, onAdd: () -> Unit, onBookClick: (ShelfBook) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, top = 16.dp, end = 18.dp, bottom = 20.dp),
    ) {
        item {
            Surface(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth().height(126.dp),
                color = Color.White,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(0.6.dp, TingshuDivider),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Add, "添加书籍", tint = TingshuTextDisabled, modifier = Modifier.size(34.dp))
                }
            }
        }
        items(books, key = { it.url }) { book ->
            Column(Modifier.clickable { onBookClick(book) }) {
                AsyncImage(
                    model = book.cover,
                    contentDescription = book.title,
                    modifier = Modifier.fillMaxWidth().height(126.dp).background(Color(0xFFF4F4F4)),
                    contentScale = ContentScale.Crop,
                )
                Text(book.title, color = TingshuTextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun HistoryList(history: List<History>, onHistoryClick: (History) -> Unit) {
    if (history.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无播放历史", color = TingshuTextDisabled, fontSize = 14.sp)
        }
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
        items(history.size) { index ->
            val item = history[index]
            Column(
                Modifier.fillMaxWidth().clickable { onHistoryClick(item) }
                    .padding(horizontal = 18.dp, vertical = 13.dp),
            ) {
                Text(item.title, color = TingshuTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(item.episodeTitle, color = Color(0xFF888888), fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                if (item.duration > 0L) {
                    val percent = (item.position * 100 / item.duration).coerceIn(0, 100)
                    Text("已听 $percent%", color = TingshuTextDisabled, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
