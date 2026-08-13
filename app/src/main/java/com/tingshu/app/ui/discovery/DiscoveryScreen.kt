package com.tingshu.app.ui.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookCategory
import com.tingshu.app.data.model.WebSource
import com.tingshu.app.ui.components.ThinDivider
import com.tingshu.app.ui.navigation.NavState
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuPillBackground
import com.tingshu.app.ui.theme.TingshuText
import com.tingshu.app.ui.theme.TingshuTextDisabled
import com.tingshu.app.ui.theme.TingshuTextPrimary
import com.tingshu.app.ui.theme.TingshuTextSecondary
import kotlinx.coroutines.launch

/**
 * 发现页高度还原旧 App：站源胶囊、横向分类和紧凑书目行。
 *
 * @author long
 */
@Composable
fun DiscoveryScreen(navController: NavHostController) {
    val repository = remember { App.instance.sourceRepository }
    val defaultCode by repository.defaultSourceCode.collectAsState()
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<WebSource?>(null) }
    var categories by remember { mutableStateOf<List<BookCategory>>(emptyList()) }
    var selectedCategory by remember { mutableIntStateOf(0) }
    var books by remember { mutableStateOf<List<Book>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadDiscovery() {
        loading = true
        error = null
        scope.launch {
            try {
                val currentSource = repository.getDefaultSource()
                val currentCategories = repository.getCategories(currentSource)
                source = currentSource
                categories = currentCategories
                selectedCategory = selectedCategory.coerceIn(0, (currentCategories.size - 1).coerceAtLeast(0))
                books = currentCategories.getOrNull(selectedCategory)?.let {
                    repository.fetchCategory(currentSource, it)
                }.orEmpty()
            } catch (exception: Exception) {
                error = exception.message ?: "获取站源失败"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(defaultCode) { loadDiscovery() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        DiscoveryTopBar(
            source = source,
            onSourceClick = { navController.navigate("source-management") },
            onSearch = { navController.navigate("search") },
        )
        if (categories.isNotEmpty()) {
            CategoryTabs(
                categories = categories,
                selectedIndex = selectedCategory,
                onSelected = { index ->
                    selectedCategory = index
                    val currentSource = source ?: return@CategoryTabs
                    loading = true
                    scope.launch {
                        try {
                            books = repository.fetchCategory(currentSource, categories[index])
                            error = null
                        } catch (exception: Exception) {
                            error = exception.message ?: "分类加载失败"
                        } finally {
                            loading = false
                        }
                    }
                },
            )
            ThinDivider()
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TingshuOrange)
            }
            error != null -> DiscoveryError(message = error.orEmpty(), onRetry = ::loadDiscovery)
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(books, key = { "${it.sourceCode}:${it.detailUrl}" }) { book ->
                    DiscoveryBookRow(book) {
                        NavState.selectBook(book)
                        navController.navigate("detail")
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryTopBar(source: WebSource?, onSourceClick: () -> Unit, onSearch: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(TingshuPillBackground)
                .clickable(onClick = onSourceClick)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Language, null, tint = TingshuTextDisabled, modifier = Modifier.size(16.dp))
            Text(
                text = source?.baseUrl ?: "正在加载书源",
                color = TingshuText,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            Text("[ ${source?.name ?: "网站名"} ]", color = TingshuText, fontSize = 13.sp)
            Icon(Icons.Default.KeyboardArrowDown, null, tint = TingshuText, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onSearch, modifier = Modifier.size(45.dp, 38.dp)) {
            Icon(Icons.Default.Search, contentDescription = "搜索", tint = TingshuTextPrimary, modifier = Modifier.size(27.dp))
        }
    }
}

@Composable
private fun CategoryTabs(
    categories: List<BookCategory>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(42.dp).horizontalScroll(rememberScrollState()).padding(start = 10.dp, end = 15.dp),
    ) {
        categories.forEachIndexed { index, category ->
            Column(
                modifier = Modifier
                    .height(42.dp)
                    .clickable { onSelected(index) }
                    .padding(horizontal = 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text(
                    text = category.name,
                    color = if (index == selectedIndex) TingshuTextPrimary else TingshuTextDisabled,
                    fontSize = if (index == selectedIndex) 15.sp else 14.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Box(
                    Modifier
                        .size(width = 20.dp, height = 2.dp)
                        .background(if (index == selectedIndex) TingshuOrange else androidx.compose.ui.graphics.Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun DiscoveryBookRow(book: Book, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 18.dp, top = 15.dp, end = 18.dp),
    ) {
        AsyncImage(
            model = book.cover,
            contentDescription = book.title,
            modifier = Modifier.size(width = 74.dp, height = 100.dp).clip(RoundedCornerShape(2.dp)).background(TingshuPillBackground),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(start = 13.dp, top = 3.dp)) {
            Text(book.title, color = TingshuTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                text = listOf(book.author, book.sourceName).filter { it.isNotBlank() }.joinToString("  "),
                color = TingshuTextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = book.desc,
                color = TingshuTextSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun DiscoveryError(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(95.dp).clip(CircleShape).background(TingshuPillBackground))
        Text(message.ifBlank { "获取站源失败" }, color = TingshuTextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        Text(
            text = "点 击 重 试",
            color = TingshuTextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 25.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFFFFC107))
                .clickable(onClick = onRetry).padding(horizontal = 30.dp, vertical = 13.dp),
        )
    }
}
