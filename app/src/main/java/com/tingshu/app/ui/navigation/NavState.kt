package com.tingshu.app.ui.navigation

import com.tingshu.app.data.model.Book

/** 跨页面传递选中的书（简化导航参数传递） */
object NavState {
    var selectedBook: Book? = null
        private set
    var detailUrl: String = ""
        private set

    fun selectBook(book: Book) {
        selectedBook = book
        detailUrl = book.detailUrl
    }
}
