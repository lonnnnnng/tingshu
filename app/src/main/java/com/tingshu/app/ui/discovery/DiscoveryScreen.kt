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
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.LinearProgressIndicator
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
import com.tingshu.app.data.source.SourceDefinition
import com.tingshu.app.ui.components.ThinDivider
import com.tingshu.app.ui.navigation.NavState
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuPillBackground
import com.tingshu.app.ui.theme.TingshuText
import com.tingshu.app.ui.theme.TingshuTextDisabled
import com.tingshu.app.ui.theme.TingshuTextPrimary
import com.tingshu.app.ui.theme.TingshuTextSecondary
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

/**
 * 发现页沿用旧 App 的紧凑书目布局；分类内容以当前站点实际分类页为准。
 *
 * @author long
 */
@Composable
fun DiscoveryScreen(navController: NavHostController) {
    val repository = remember { App.instance.sourceRepository }
    val defaultCode by repository.defaultSourceCode.collectAsState()
    val unsupportedBookUrls by repository.unsupportedBookUrls.collectAsState()
    val scope = rememberCoroutineScope()
    val cached = NavState.discoverySnapshot?.takeIf { defaultCode.isBlank() || it.source.id == defaultCode }
    var source by remember(defaultCode) { mutableStateOf(cached?.source) }
    var categories by remember(defaultCode) { mutableStateOf(cached?.categories.orEmpty()) }
    var selectedCategory by remember(defaultCode) { mutableIntStateOf(cached?.selectedCategory ?: 0) }
    var categoryPanelVisible by remember { mutableStateOf(false) }
    var books by remember(defaultCode) { mutableStateOf(cached?.books.orEmpty()) }
    var loadedPage by remember(defaultCode) { mutableIntStateOf(cached?.loadedPage ?: 0) }
    var canLoadMore by remember(defaultCode) { mutableStateOf(cached?.canLoadMore ?: false) }
    var loading by remember(defaultCode) { mutableStateOf(cached == null) }
    var error by remember { mutableStateOf<String?>(null) }
    val visibleBooks = remember(books, unsupportedBookUrls) {
        books.filterNot { it.detailUrl in unsupportedBookUrls }
    }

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
                val currentCategory = currentCategories.getOrNull(selectedCategory)
                books = currentCategory?.let {
                    repository.fetchCategory(currentSource, it)
                }.orEmpty()
                loadedPage = if (currentCategory == null) 0 else 1
                canLoadMore = currentCategory?.pageUrlTemplate?.isNotBlank() == true
                NavState.saveDiscovery(
                    currentSource,
                    currentCategories,
                    selectedCategory,
                    books,
                    loadedPage,
                    canLoadMore,
                )
            } catch (exception: Exception) {
                error = exception.message ?: "获取站源失败"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(defaultCode) {
        // long：已有会话快照时直接恢复列表，避免从详情页返回后再次出现整页网络 Loading。
        if (cached == null) loadDiscovery()
    }

    LaunchedEffect(source?.id, selectedCategory, visibleBooks.size, canLoadMore, loadedPage) {
        if (loading || !canLoadMore || visibleBooks.size >= DISCOVERY_TARGET_BOOKS) return@LaunchedEffect
        val currentSource = source ?: return@LaunchedEffect
        val currentCategory = categories.getOrNull(selectedCategory) ?: return@LaunchedEffect
        if (loadedPage >= MAX_DISCOVERY_PAGES || currentCategory.pageUrlTemplate.isBlank()) {
            canLoadMore = false
            return@LaunchedEffect
        }

        val nextPage = loadedPage + 1
        loading = true
        try {
            val nextBooks = repository.fetchCategory(currentSource, currentCategory, nextPage)
            val mergedBooks = (books + nextBooks).distinctBy { it.detailUrl }
            // 站点返回空页或重复页时立即停止，避免无效分页请求形成循环。
            canLoadMore = nextBooks.isNotEmpty() && mergedBooks.size > books.size && nextPage < MAX_DISCOVERY_PAGES
            books = mergedBooks
            loadedPage = nextPage
            NavState.saveDiscovery(
                currentSource,
                categories,
                selectedCategory,
                books,
                loadedPage,
                canLoadMore,
            )
            error = null
        } catch (exception: CancellationException) {
            // 页面切换或探测结果更新会取消旧补页任务，取消属于正常生命周期，不应显示成加载失败。
            throw exception
        } catch (exception: Exception) {
            canLoadMore = false
            if (visibleBooks.isEmpty()) error = exception.message ?: "分类补充加载失败"
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        DiscoveryTopBar(
            source = source,
            onSourceClick = { navController.navigate("source-management") },
            onSearch = { navController.navigate("search") },
        )
        if (categories.isNotEmpty()) {
            CategorySelector(
                categories = categories,
                selectedIndex = selectedCategory,
                expanded = categoryPanelVisible,
                onExpandedChange = { categoryPanelVisible = it },
                onSelected = { index ->
                    selectedCategory = index
                    categoryPanelVisible = false
                    val currentSource = source ?: return@CategorySelector
                    loadedPage = 0
                    canLoadMore = false
                    loading = true
                    scope.launch {
                        try {
                            books = repository.fetchCategory(currentSource, categories[index])
                            loadedPage = 1
                            canLoadMore = categories[index].pageUrlTemplate.isNotBlank()
                            NavState.saveDiscovery(
                                currentSource,
                                categories,
                                index,
                                books,
                                loadedPage,
                                canLoadMore,
                            )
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
            loading && visibleBooks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TingshuOrange)
            }
            error != null -> DiscoveryError(message = error.orEmpty(), onRetry = ::loadDiscovery)
            visibleBooks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无可播放内容", color = TingshuTextSecondary, fontSize = 14.sp)
            }
            else -> Box(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(visibleBooks, key = { "${it.sourceCode}:${it.detailUrl}" }) { book ->
                        DiscoveryBookRow(book) {
                            NavState.selectBook(book)
                            navController.navigate("detail")
                        }
                    }
                }
                if (loading) {
                    LinearProgressIndicator(
                        color = TingshuOrange,
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    )
                }
            }
        }
    }
}

private const val DISCOVERY_TARGET_BOOKS = 6
private const val MAX_DISCOVERY_PAGES = 5

@Composable
private fun DiscoveryTopBar(source: SourceDefinition?, onSourceClick: () -> Unit, onSearch: () -> Unit) {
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
private fun CategorySelector(
    categories: List<BookCategory>,
    selectedIndex: Int,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelected: (Int) -> Unit,
) {
    val selected = categories[selectedIndex.coerceIn(categories.indices)]
    var visibleGroupId by remember(selected.groupId, expanded) { mutableStateOf(selected.groupId) }
    val groups = categories.distinctBy { it.groupId }
    val visibleCategories = categories.filter { it.groupId == visibleGroupId }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clickable { onExpandedChange(!expanded) }
                .padding(horizontal = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("分类", color = TingshuTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "${selected.groupName} · ${selected.name}",
                color = TingshuTextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(start = 14.dp),
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "收起分类" else "展开分类",
                tint = TingshuTextDisabled,
                modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth().height(40.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                groups.forEach { group ->
                    val active = group.groupId == visibleGroupId
                    Text(
                        text = group.groupName,
                        color = if (active) TingshuOrange else TingshuTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.clickable { visibleGroupId = group.groupId }.padding(horizontal = 11.dp, vertical = 10.dp),
                    )
                }
            }
            // 70ts 当前最大分组为 11 项，固定四列可避免分类名称改变时挤压或跳动。
            visibleCategories.chunked(4).forEach { rowCategories ->
                Row(Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 8.dp)) {
                    rowCategories.forEach { category ->
                        val index = categories.indexOfFirst { it.id == category.id }
                        val active = index == selectedIndex
                        Box(
                            modifier = Modifier.weight(1f).height(38.dp).clickable { onSelected(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = category.name,
                                color = if (active) TingshuOrange else TingshuText,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                    repeat(4 - rowCategories.size) { Box(Modifier.weight(1f).width(1.dp)) }
                }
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
