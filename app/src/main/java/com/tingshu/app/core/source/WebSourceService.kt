package com.tingshu.app.core.source

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tingshu.app.core.network.HttpClient
import com.tingshu.app.core.rule.RuleParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.model.WebSource
import org.jsoup.Jsoup

/** 书源服务：加载配置、搜索、详情、目录抓取 */
class WebSourceService {

    private val gson = Gson()

    /** 默认书源配置地址（远程 GitHub，可替换） */
    var configUrl: String = "https://raw.githubusercontent.com/lonnnnnng/config01/refs/heads/main/book.json"

    private var sources: List<WebSource> = emptyList()

    /** 加载远程书源配置 */
    suspend fun loadSources(): List<WebSource> = withContext(Dispatchers.IO) {
        android.util.Log.d("TingShu", "loadSources url=$configUrl")
        val json = HttpClient.get(configUrl)
        android.util.Log.d("TingShu", "loadSources jsonLen=${json.length} head=${json.take(80)}")
        val type = object : TypeToken<List<WebSource>>() {}.type
        sources = gson.fromJson(json, type) ?: emptyList()
        return@withContext sources
    }

    fun getSources(): List<WebSource> = sources

    /** 在所有支持搜索的书源中搜索 */
    suspend fun searchAll(keyword: String): List<Book> = withContext(Dispatchers.IO) {
        val searchable = sources.filter { it.supportSearch }
        val results = searchable.map { src ->
            try {
                searchInSource(src, keyword)
            } catch (e: Exception) {
                emptyList<Book>()
            }
        }
        return@withContext results.flatten()
    }

    /** 在单个书源中搜索 */
    suspend fun searchInSource(src: WebSource, keyword: String): List<Book> = withContext(Dispatchers.IO) {
        android.util.Log.d("TingShu", "searchInSource ${src.name} kw=$keyword")
        val html = if (src.reqType == "post" && src.searchPostData.isNotBlank()) {
            val form = parsePostData(src.searchPostData, keyword)
            HttpClient.postForm(src.searchUrl, form, src.userAgent)
        } else {
            val url = src.searchUrl.replace("{search}", java.net.URLEncoder.encode(keyword, "UTF-8"))
            HttpClient.get(url, src.userAgent)
        }
        val doc = Jsoup.parse(html, src.baseUrl)
        val items = RuleParser.selectElements(doc, src.ruleSearchList)
        val books = mutableListOf<Book>()
        for (el in items) {
            val link = RuleParser.parseString(el, src.ruleSearchLink)
            if (link.isBlank()) continue
            val title = RuleParser.parseString(el, src.ruleSearchTitle)
            if (title.isBlank()) continue
            books.add(
                Book(
                    title = title,
                    author = RuleParser.parseString(el, src.ruleSearchAuthor),
                    cover = withPrefix(RuleParser.parseString(el, src.ruleSearchCover), src.searchCoverPrefix),
                    desc = RuleParser.parseString(el, src.ruleSearchDesc),
                    status = RuleParser.parseString(el, src.ruleSearchStatus),
                    detailUrl = withPrefix(link, src.searchLinkPrefix, src.baseUrl),
                    source = src,
                )
            )
        }
        return@withContext books
    }

    /** 抓取书籍详情 + 目录 */
    suspend fun fetchDetail(book: Book): BookDetail = withContext(Dispatchers.IO) {
        val src = book.source ?: throw IllegalStateException("no source")
        android.util.Log.d("TingShu", "fetchDetail ${book.title} url=${book.detailUrl}")
        val html = HttpClient.get(book.detailUrl, src.userAgent)
        android.util.Log.d("TingShu", "fetchDetail htmlLen=${html.length} epRule=${src.ruleEpisodeList}")
        val doc = Jsoup.parse(html, book.detailUrl)

        // 目录（章节列表）
        val episodes = mutableListOf<Episode>()
        val epItems = RuleParser.selectElements(doc, src.ruleEpisodeList)
        for (el in epItems) {
            val link = RuleParser.parseString(el, src.ruleEpisodeLink)
            val name = RuleParser.parseString(el, src.ruleEpisodeName)
            if (name.isBlank()) continue
            episodes.add(Episode(title = name, link = withPrefix(link, src.ruleEpisodeLinkPrefix, src.baseUrl)))
        }

        return@withContext BookDetail(
            title = RuleParser.parseString(doc, src.ruleSeasonTitle).ifBlank { book.title },
            cover = withPrefix(RuleParser.parseString(doc, src.ruleSeasonCover), src.ruleSeasonCoverPrefix),
            author = book.author,
            desc = RuleParser.parseString(doc, src.ruleSeasonDesc).ifBlank { book.desc },
            episodes = episodes,
            detailUrl = book.detailUrl,
            source = src,
        )
    }

    /** 解析 POST 表单数据，{search} 替换为关键词 */
    private fun parsePostData(data: String, keyword: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (pair in data.split("&")) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            if (idx < 0) continue
            val k = pair.substring(0, idx)
            val v = pair.substring(idx + 1).replace("{search}", keyword)
            map[k] = v
        }
        return map
    }

    /** URL 拼接：先加 prefix，再保证是绝对 URL */
    private fun withPrefix(url: String, prefix: String, base: String = ""): String {
        if (url.isBlank()) return ""
        if (url.startsWith("http")) return url
        var result = if (prefix.isNotBlank() && !url.startsWith(prefix)) prefix + url else url
        if (!result.startsWith("http") && base.isNotBlank()) {
            result = base.trimEnd('/') + "/" + result.trimStart('/')
        }
        return result
    }
}
