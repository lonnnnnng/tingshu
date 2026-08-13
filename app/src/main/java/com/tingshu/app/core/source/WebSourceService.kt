package com.tingshu.app.core.source

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.gson.JsonObject
import com.tingshu.app.core.network.HttpClient
import com.tingshu.app.core.rule.RuleParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.model.BookCategory
import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.model.WebSource
import org.jsoup.Jsoup

/** 书源服务：加载配置、搜索、详情、目录抓取 */
class WebSourceService {

    private val gson = Gson()

    /** 加载远程书源配置 */
    suspend fun loadSources(configUrl: String): List<WebSource> = withContext(Dispatchers.IO) {
        android.util.Log.d("TingShu", "loadSources url=$configUrl")
        val json = HttpClient.get(configUrl)
        android.util.Log.d("TingShu", "loadSources jsonLen=${json.length}")
        val type = object : TypeToken<List<WebSource>>() {}.type
        return@withContext gson.fromJson<List<WebSource>>(normalizeLegacyJson(json), type) ?: emptyList()
    }

    /**
     * 旧书源文件中存在 `\_`、`\*` 等非标准 JSON 转义；它们原意是普通字符。
     * 这里只移除 JSON 规范未定义的反斜杠，合法转义和 Unicode 转义保持不变。
     */
    internal fun normalizeLegacyJson(json: String): String {
        return json.replace(Regex("""\\(?!["\\/bfnrtu])"""), "")
    }

    /** 在所有支持搜索的书源中搜索 */
    suspend fun searchAll(sources: List<WebSource>, keyword: String): List<Book> = supervisorScope {
        val searchable = sources.filter { it.supportSearch }
        // 书源站点响应速度差异很大，并发搜索可避免单个慢源阻塞所有结果。
        searchable.map { src ->
            async(Dispatchers.IO) {
                try {
                    searchInSource(src, keyword)
                } catch (e: Exception) {
                    android.util.Log.w("TingShu", "search failed source=${src.code}: ${e.message}")
                    emptyList()
                }
            }
        }.awaitAll().flatten()
    }

    /** 在单个书源中搜索 */
    suspend fun searchInSource(src: WebSource, keyword: String): List<Book> = withContext(Dispatchers.IO) {
        android.util.Log.d("TingShu", "searchInSource ${src.name} kw=$keyword")
        if (src.code == LIBRIVOX_SOURCE_CODE) {
            val encodedKeyword = java.net.URLEncoder.encode(keyword, "UTF-8")
            val url = "$LIBRIVOX_API?format=json&extended=1&coverart=1&title=$encodedKeyword&limit=30"
            return@withContext parseLibrivoxBooks(HttpClient.get(url), src)
        }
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
                    cover = withPrefix(RuleParser.parseString(el, src.ruleSearchCover), src.searchCoverPrefix, src.baseUrl),
                    desc = RuleParser.parseString(el, src.ruleSearchDesc),
                    status = RuleParser.parseString(el, src.ruleSearchStatus),
                    detailUrl = withPrefix(link, src.searchLinkPrefix, src.baseUrl),
                    sourceCode = src.code,
                    sourceName = src.name,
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
        if (src.code == LIBRIVOX_SOURCE_CODE) {
            return@withContext fetchLibrivoxDetail(book, src)
        }
        val html = HttpClient.get(book.detailUrl, src.userAgent)
        android.util.Log.d("TingShu", "fetchDetail htmlLen=${html.length} epRule=${src.ruleEpisodeList}")
        val doc = Jsoup.parse(html, book.detailUrl)

        val episodes = parseEpisodes(doc, src)
        val pageItems = RuleParser.selectElements(doc, src.ruleEpisodePagesList)
        val pageUrls = pageItems.mapNotNull { element ->
            val pageLink = RuleParser.parseString(element, src.ruleEpisodePagesLink)
            if (pageLink.isBlank()) null else withPrefix(pageLink, src.ruleEpisodePagesLinkPrefix, src.baseUrl)
        }.distinct().filterNot { it == book.detailUrl }

        return@withContext BookDetail(
            title = RuleParser.parseString(doc, src.ruleSeasonTitle).ifBlank { book.title },
            cover = withPrefix(
                RuleParser.parseString(doc, src.ruleSeasonCover),
                src.ruleSeasonCoverPrefix,
                src.baseUrl,
            ),
            author = book.author,
            desc = RuleParser.parseString(doc, src.ruleSeasonDesc).ifBlank { book.desc },
            episodes = episodes.distinctBy { it.link.ifBlank { it.title } },
            episodePageUrls = pageUrls,
            detailUrl = book.detailUrl,
            source = src,
        )
    }

    /**
     * 分页目录按每批最多 4 页并发抓取，既缩短大目录等待时间，也避免瞬间请求全部页面。
     * 返回值始终按分页配置顺序合并，章节顺序不会因网络响应先后变化。
     */
    suspend fun fetchEpisodePages(detail: BookDetail): List<Episode> = withContext(Dispatchers.IO) {
        val source = detail.source ?: return@withContext emptyList()
        val result = mutableListOf<Episode>()
        detail.episodePageUrls.chunked(4).forEach { batch ->
            val pageResults = supervisorScope {
                batch.map { pageUrl ->
                    async {
                        runCatching {
                            val pageHtml = HttpClient.get(pageUrl, source.userAgent, referer = detail.detailUrl)
                            parseEpisodes(Jsoup.parse(pageHtml, pageUrl), source)
                        }.onFailure {
                            android.util.Log.w("TingShu", "episode page failed url=$pageUrl: ${it.message}")
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            pageResults.forEach(result::addAll)
        }
        result.distinctBy { it.link.ifBlank { it.title } }
    }

    private fun parseEpisodes(document: org.jsoup.nodes.Document, source: WebSource): MutableList<Episode> {
        val result = mutableListOf<Episode>()
        for (element in RuleParser.selectElements(document, source.ruleEpisodeList)) {
            val link = RuleParser.parseString(element, source.ruleEpisodeLink)
            val name = RuleParser.parseString(element, source.ruleEpisodeName)
            if (name.isBlank()) continue
            result += Episode(
                title = name,
                link = withPrefix(link, source.ruleEpisodeLinkPrefix, source.baseUrl),
            )
        }
        return result
    }

    fun getCategories(source: WebSource): List<BookCategory> {
        val titles = parseStringList(source.categoryTitlesJson)
        val firstPages = parseStringList(source.categoryPageOneJson)
        val commonPages = parseStringList(source.categoryPageCommonJson)
        return titles.mapIndexedNotNull { index, title ->
            val common = commonPages.getOrNull(index).orEmpty()
            val first = firstPages.getOrNull(index).orEmpty()
            if (title.isBlank() || (common.isBlank() && first.isBlank())) return@mapIndexedNotNull null
            BookCategory(
                id = "${source.code}-$index",
                name = title,
                firstPageUrl = withPrefix(first, "", source.baseUrl),
                pageUrlTemplate = common.ifBlank { first },
            )
        }
    }

    suspend fun fetchCategory(
        source: WebSource,
        category: BookCategory,
        page: Int = 1,
    ): List<Book> = withContext(Dispatchers.IO) {
        if (source.code == LIBRIVOX_SOURCE_CODE) {
            val offset = ((page - 1).coerceAtLeast(0) * 20).toString()
            val url = category.pageUrlTemplate.replace("{offset}", offset)
            return@withContext parseLibrivoxBooks(HttpClient.get(url), source)
        }
        val rawUrl = if (page == 1 && category.firstPageUrl.isNotBlank()) {
            category.firstPageUrl
        } else {
            category.pageUrlTemplate.replace("{page}", page.toString())
        }
        val url = withPrefix(rawUrl, "", source.baseUrl)
        val html = HttpClient.get(url, source.userAgent)
        val document = Jsoup.parse(html, url)
        RuleParser.selectElements(document, source.ruleCategoryList).mapNotNull { element ->
            val link = RuleParser.parseString(element, source.ruleCategoryLink)
            val title = RuleParser.parseString(element, source.ruleCategoryTitle)
            if (link.isBlank() || title.isBlank()) return@mapNotNull null
            Book(
                title = title,
                author = RuleParser.parseString(element, source.ruleCategoryAuthor),
                cover = withPrefix(
                    RuleParser.parseString(element, source.ruleCategoryCover),
                    source.categoryCoverPrefix,
                    source.baseUrl,
                ),
                desc = RuleParser.parseString(element, source.ruleCategoryDesc),
                status = RuleParser.parseString(element, source.ruleCategoryStatus),
                detailUrl = withPrefix(link, source.categoryLinkPrefix, source.baseUrl),
                sourceCode = source.code,
                sourceName = source.name,
                source = source,
            )
        }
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

    private fun parseStringList(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            gson.fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type)
        }.getOrDefault(emptyList())
    }

    /** LibriVox 官方 API 返回公共领域作品；详情 URL 使用项目 ID，章节直接给出可 Range 的 MP3。 */
    private fun parseLibrivoxBooks(json: String, source: WebSource): List<Book> {
        val root = gson.fromJson(json, JsonObject::class.java)
        return root.getAsJsonArray("books")?.mapNotNull { item ->
            val book = item.asJsonObject
            val id = book.string("id")
            val title = book.string("title")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            Book(
                title = title,
                author = book.getAsJsonArray("authors")
                    ?.mapNotNull { author ->
                        author.asJsonObject.let { data ->
                            listOf(data.string("first_name"), data.string("last_name"))
                                .filter(String::isNotBlank)
                                .joinToString(" ")
                                .takeIf(String::isNotBlank)
                        }
                    }
                    ?.joinToString(", ")
                    .orEmpty(),
                cover = book.string("coverart_jpg").ifBlank { book.string("coverart_thumbnail") },
                desc = Jsoup.parse(book.string("description")).text(),
                status = listOf(book.string("language"), "${book.string("num_sections")} chapters")
                    .filter(String::isNotBlank)
                    .joinToString("  "),
                detailUrl = "$LIBRIVOX_API?format=json&extended=1&coverart=1&id=$id",
                sourceCode = source.code,
                sourceName = source.name,
                source = source,
            )
        }.orEmpty()
    }

    private fun fetchLibrivoxDetail(book: Book, source: WebSource): BookDetail {
        val root = gson.fromJson(HttpClient.get(book.detailUrl), JsonObject::class.java)
        val data = root.getAsJsonArray("books")?.firstOrNull()?.asJsonObject
            ?: throw IllegalStateException("公共版权书库未返回作品详情")
        val episodes = data.getAsJsonArray("sections")?.mapNotNull { item ->
            val section = item.asJsonObject
            val mediaUrl = section.string("listen_url")
            if (mediaUrl.isBlank()) return@mapNotNull null
            Episode(
                title = section.string("title").ifBlank { "Chapter ${section.string("section_number")}" },
                link = mediaUrl,
            )
        }.orEmpty()
        if (episodes.isEmpty()) throw IllegalStateException("该作品没有可播放章节")
        return BookDetail(
            title = data.string("title").ifBlank { book.title },
            cover = data.string("coverart_jpg").ifBlank { data.string("coverart_thumbnail") },
            author = book.author,
            desc = Jsoup.parse(data.string("description")).text(),
            episodes = episodes,
            detailUrl = book.detailUrl,
            source = source,
        )
    }

    private fun JsonObject.string(name: String): String =
        get(name)?.takeUnless { it.isJsonNull }?.asString.orEmpty()

    /** URL 拼接：先加 prefix，再保证是绝对 URL */
    internal fun withPrefix(url: String, prefix: String, base: String = ""): String {
        if (url.isBlank()) return ""
        if (url.startsWith("http")) return url
        var result = if (prefix.isNotBlank() && !url.startsWith(prefix)) prefix + url else url
        if (!result.startsWith("http") && base.isNotBlank()) {
            result = base.trimEnd('/') + "/" + result.trimStart('/')
        }
        return result
    }

    companion object {
        private const val LIBRIVOX_SOURCE_CODE = "librivox"
        private const val LIBRIVOX_API = "https://librivox.org/api/feed/audiobooks"
    }
}
