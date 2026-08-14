package com.tingshu.app.ui.search

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tingshu.app.App
import com.tingshu.app.data.model.Book
import com.tingshu.app.ui.navigation.NavState
import com.tingshu.app.ui.theme.TingshuDivider
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuPillBackground
import com.tingshu.app.ui.theme.TingshuText
import com.tingshu.app.ui.theme.TingshuTextDisabled
import com.tingshu.app.ui.theme.TingshuTextPrimary
import com.tingshu.app.ui.theme.TingshuTextSecondary
import kotlinx.coroutines.launch

/** @author long */
@Composable
fun SearchScreen(navController: NavHostController) {
    val context = LocalContext.current
    val repository = remember { App.instance.sourceRepository }
    val unsupportedBookUrls by repository.unsupportedBookUrls.collectAsState()
    val scope = rememberCoroutineScope()
    val cached = NavState.searchSnapshot
    var keyword by remember { mutableStateOf(cached?.keyword.orEmpty()) }
    var results by remember { mutableStateOf(cached?.results.orEmpty()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var recentKeywords by remember { mutableStateOf(loadRecentKeywords(context)) }
    val visibleResults = remember(results, unsupportedBookUrls) {
        results.filterNot { it.detailUrl in unsupportedBookUrls }
    }

    fun search(requestedKeyword: String = keyword) {
        val normalized = requestedKeyword.trim()
        if (normalized.isBlank() || loading) return
        loading = true
        error = null
        scope.launch {
            try {
                results = repository.searchAll(normalized)
                NavState.saveSearch(normalized, results)
                // 搜索成功发起后即记录关键词，让用户即使遇到临时源故障也能快速重试。
                recentKeywords = saveRecentKeyword(context, normalized, recentKeywords)
            } catch (exception: Exception) {
                error = exception.message ?: "搜索失败"
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = navController::popBackStack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = TingshuText)
            }
            Row(
                modifier = Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(17.dp))
                    .background(TingshuPillBackground).padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, tint = TingshuTextDisabled, modifier = Modifier.size(17.dp))
                Box(Modifier.weight(1f).padding(start = 7.dp)) {
                    if (keyword.isEmpty()) {
                        Text("点此输入搜索内容...", color = TingshuTextDisabled, fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = keyword,
                        onValueChange = {
                            keyword = it
                            if (it.isBlank()) {
                                results = emptyList()
                                NavState.saveSearch("", emptyList())
                                error = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = TingshuText, fontSize = 15.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                    )
                }
            }
            Text(
                if (loading) "搜索中" else "搜索",
                color = if (keyword.isBlank() || loading) TingshuTextDisabled else TingshuText,
                fontSize = 15.sp,
                modifier = Modifier.clickable(enabled = keyword.isNotBlank() && !loading) { search() }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(TingshuDivider))

        when {
            loading && visibleResults.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                CircularProgressIndicator(color = TingshuOrange, modifier = Modifier.padding(top = 40.dp).size(28.dp))
            }
            error != null -> Text(
                error.orEmpty(),
                color = Color(0xFFD32F2F),
                fontSize = 14.sp,
                modifier = Modifier.padding(20.dp),
            )
            visibleResults.isNotEmpty() -> Box(Modifier.fillMaxSize()) {
                LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(visibleResults, key = { "${it.sourceCode}:${it.detailUrl}" }) { book ->
                        SearchResultRow(book) {
                            NavState.selectBook(book)
                            navController.navigate("detail")
                        }
                    }
                }
                if (loading) LinearProgressIndicator(
                    color = TingshuOrange,
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                )
            }
            keyword.isNotBlank() -> Text("无结果", color = TingshuTextSecondary, modifier = Modifier.padding(20.dp))
            else -> RecentSearches(
                keywords = recentKeywords,
                onKeywordClick = {
                    keyword = it
                    search(it)
                },
                onClear = {
                    context.getSharedPreferences(SEARCH_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
                    recentKeywords = emptyList()
                },
            )
        }
    }
}

@Composable
private fun SearchResultRow(book: Book, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        AsyncImage(
            model = book.cover,
            contentDescription = book.title,
            modifier = Modifier.size(width = 74.dp, height = 100.dp).clip(RoundedCornerShape(2.dp))
                .background(TingshuPillBackground),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(start = 13.dp, top = 2.dp)) {
            Text(book.title, color = TingshuTextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(book.author.ifBlank { "未知" }, book.sourceName.ifBlank { book.source?.name.orEmpty() })
                    .filter { it.isNotBlank() }.joinToString("  "),
                color = TingshuTextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                book.desc.ifBlank { book.status },
                color = TingshuTextSecondary,
                fontSize = 11.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 9.dp),
            )
        }
    }
}

@Composable
private fun RecentSearches(keywords: List<String>, onKeywordClick: (String) -> Unit, onClear: () -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().height(45.dp).padding(start = 20.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("最近搜索", color = Color(0xFF666666), fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (keywords.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.DeleteOutline, "清空最近搜索", tint = TingshuTextSecondary)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color(0xFFF2F2F2)))
        keywords.forEach { keyword ->
            Text(
                keyword,
                color = TingshuText,
                fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clickable { onKeywordClick(keyword) }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
        if (keywords.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("暂无搜索记录", color = TingshuTextDisabled, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
}

private const val SEARCH_PREFS = "search_history"
private const val KEY_RECENT_KEYWORDS = "recent_keywords"

private fun loadRecentKeywords(context: Context): List<String> = context
    .getSharedPreferences(SEARCH_PREFS, Context.MODE_PRIVATE)
    .getString(KEY_RECENT_KEYWORDS, "")
    .orEmpty()
    .split('\n')
    .filter { it.isNotBlank() }

private fun saveRecentKeyword(context: Context, keyword: String, current: List<String>): List<String> {
    val next = (listOf(keyword) + current.filterNot { it == keyword }).take(10)
    context.getSharedPreferences(SEARCH_PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_RECENT_KEYWORDS, next.joinToString("\n")).apply()
    return next
}
