package com.tingshu.app.ui.navigation

import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookCategory
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.source.SourceDefinition

/**
 * 保存当前导航会话中的页面数据，返回上一页时直接恢复原生页面状态，避免重复抓站造成整页白屏。
 *
 * @author long
 */
object NavState {
    var selectedBook: Book? = null
        private set
    var detailUrl: String = ""
        private set

    var discoverySnapshot: DiscoverySnapshot? = null
        private set
    var searchSnapshot: SearchSnapshot? = null
        private set
    private val detailSnapshots = mutableMapOf<String, DetailSnapshot>()

    fun selectBook(book: Book) {
        selectedBook = book
        detailUrl = book.detailUrl
    }

    fun saveDiscovery(
        source: SourceDefinition,
        categories: List<BookCategory>,
        selectedCategory: Int,
        books: List<Book>,
        loadedPage: Int,
        canLoadMore: Boolean,
    ) {
        discoverySnapshot = DiscoverySnapshot(source, categories, selectedCategory, books, loadedPage, canLoadMore)
    }

    fun saveSearch(keyword: String, results: List<Book>) {
        searchSnapshot = SearchSnapshot(keyword, results)
    }

    fun detailSnapshot(url: String): DetailSnapshot? = detailSnapshots[url]

    fun saveDetail(url: String, detail: BookDetail, selectedPage: Int, episodePages: Map<Int, List<Episode>>) {
        detailSnapshots[url] = DetailSnapshot(detail, selectedPage, episodePages.toMap())
    }
}

data class DiscoverySnapshot(
    val source: SourceDefinition,
    val categories: List<BookCategory>,
    val selectedCategory: Int,
    val books: List<Book>,
    val loadedPage: Int,
    val canLoadMore: Boolean,
)

data class SearchSnapshot(val keyword: String, val results: List<Book>)

data class DetailSnapshot(
    val detail: BookDetail,
    val selectedPage: Int,
    val episodePages: Map<Int, List<Episode>>,
)
