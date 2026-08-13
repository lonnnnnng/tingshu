package com.tingshu.app.core.source.v2

import com.tingshu.app.core.network.HttpResponse
import com.tingshu.app.core.network.HttpTransport
import com.tingshu.app.core.network.OkHttpTransport
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookCategory
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.model.Episode
import com.tingshu.app.data.source.FieldSpec
import com.tingshu.app.data.source.FieldValue
import com.tingshu.app.data.source.RequestSpec
import com.tingshu.app.data.source.ResponseSpec
import com.tingshu.app.data.source.SourceDefinition
import com.tingshu.app.data.source.TransformSpec
import com.tingshu.app.data.source.TransformType
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * 声明式书源引擎只解释受控请求、CSS 选择器和白名单文本变换；站点特殊播放器不在此执行。
 *
 * @author long
 */
class SourceEngine(private val transport: HttpTransport = OkHttpTransport()) {
    suspend fun search(source: SourceDefinition, keyword: String): List<Book> = withContext(Dispatchers.IO) {
        val variables = mapOf("keyword" to keyword, "page" to "1")
        val response = execute(source, source.search.request, variables, source.baseUrl)
        parseBooks(response.body, response.finalUrl, source.search.response, source)
    }

    fun categories(source: SourceDefinition): List<BookCategory> = source.categoryGroups.flatMap { group ->
        group.items.map { category ->
            BookCategory(
                id = "${source.id}-${group.id}-${category.id}",
                groupId = group.id,
                groupName = group.name,
                name = category.name,
                firstPageUrl = category.firstPageUrl,
                pageUrlTemplate = category.pageUrlTemplate,
                responseId = category.responseId,
            )
        }
    }

    suspend fun category(source: SourceDefinition, category: BookCategory, page: Int): List<Book> =
        withContext(Dispatchers.IO) {
            val template = if (page == 1 || category.pageUrlTemplate.isBlank()) {
                category.firstPageUrl
            } else {
                category.pageUrlTemplate
            }
            if (template.isBlank()) throw SourceEngineException("分类 ${category.name} 没有可请求的页面")
            val request = RequestSpec(url = resolveUrl(source.baseUrl, renderTemplate(template, mapOf("page" to page.toString()))))
            val response = transport.execute(request, source.network, source.baseUrl)
            val responseSpec = source.categoryResponses[category.responseId]
                ?: throw SourceEngineException("分类 ${category.name} 引用了不存在的响应规则: ${category.responseId}")
            parseBooks(response.body, response.finalUrl, responseSpec, source)
        }

    suspend fun detail(book: Book, source: SourceDefinition): BookDetail = withContext(Dispatchers.IO) {
        val variables = mapOf("bookUrl" to book.detailUrl)
        val response = execute(source, source.detail.request, variables, book.detailUrl)
        val document = Jsoup.parse(response.body, response.finalUrl)
        val detailFields = extractFields(document, source.detail.response.fields, response.finalUrl)
        BookDetail(
            title = detailFields["title"].orEmpty().ifBlank { book.title },
            cover = detailFields["cover"].orEmpty().ifBlank { book.cover },
            author = detailFields["author"].orEmpty().ifBlank { book.author },
            desc = detailFields["description"].orEmpty().ifBlank { book.desc },
            episodes = parseEpisodes(document, source.episodes.response, response.finalUrl),
            episodePageUrls = parsePageUrls(document, source, response.finalUrl, book.detailUrl),
            detailUrl = book.detailUrl,
            source = source,
        )
    }

    suspend fun episodePages(detail: BookDetail): List<Episode> = withContext(Dispatchers.IO) {
        val source = detail.source ?: return@withContext emptyList()
        val result = mutableListOf<Episode>()
        detail.episodePageUrls.chunked(4).forEach { batch ->
            val pages = supervisorScope {
                batch.map { pageUrl ->
                    async {
                        runCatching {
                            val request = source.episodes.request.copy(url = pageUrl)
                            val response = transport.execute(request, source.network, detail.detailUrl)
                            parseEpisodes(Jsoup.parse(response.body, response.finalUrl), source.episodes.response, response.finalUrl)
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            pages.forEach(result::addAll)
        }
        result.distinctBy { it.link.ifBlank { it.title } }
    }

    suspend fun episodePage(detail: BookDetail, pageUrl: String): List<Episode> = withContext(Dispatchers.IO) {
        val source = detail.source ?: throw SourceEngineException("目录页没有关联 V2 书源")
        val request = source.episodes.request.copy(url = pageUrl)
        val response = transport.execute(request, source.network, detail.detailUrl)
        parseEpisodes(Jsoup.parse(response.body, response.finalUrl), source.episodes.response, response.finalUrl)
    }

    private suspend fun execute(
        source: SourceDefinition,
        spec: RequestSpec,
        variables: Map<String, String>,
        referer: String,
    ): HttpResponse {
        val request = spec.copy(
            url = resolveUrl(source.baseUrl, renderTemplate(spec.url, variables)),
            headers = spec.headers.mapValues { renderTemplate(it.value, variables) },
            form = spec.form.mapValues { renderTemplate(it.value, variables) },
        )
        return transport.execute(request, source.network, referer)
    }

    internal fun parseBooks(
        html: String,
        pageUrl: String,
        response: ResponseSpec,
        source: SourceDefinition,
    ): List<Book> {
        val document = Jsoup.parse(html, pageUrl)
        return document.select(response.list.selector).mapNotNull { element ->
            val fields = extractFields(element, response.fields, pageUrl)
            val title = fields["title"].orEmpty()
            val detailUrl = fields["detailUrl"].orEmpty()
            if (title.isBlank() || detailUrl.isBlank()) return@mapNotNull null
            Book(
                title = title,
                author = fields["author"].orEmpty(),
                cover = fields["cover"].orEmpty(),
                desc = fields["description"].orEmpty(),
                status = fields["status"].orEmpty(),
                detailUrl = detailUrl,
                sourceCode = source.id,
                sourceName = source.name,
                source = source,
            )
        }.distinctBy { it.detailUrl }
    }

    internal fun parseEpisodes(document: Document, response: ResponseSpec, pageUrl: String): List<Episode> {
        return document.select(response.list.selector).mapNotNull { element ->
            val fields = extractFields(element, response.fields, pageUrl)
            val title = fields["title"].orEmpty()
            val url = fields["episodeUrl"].orEmpty()
            if (title.isBlank() || url.isBlank()) null else Episode(title, url)
        }.distinctBy { it.link }
    }

    private fun parsePageUrls(
        document: Document,
        source: SourceDefinition,
        pageUrl: String,
        detailUrl: String,
    ): List<String> {
        val pagination = source.episodes.pagination
        return document.select(pagination.listSelector)
            .mapNotNull { extractField(it, pagination.url, pageUrl).takeIf(String::isNotBlank) }
            .distinct()
            .filterNot { normalizeUrl(it) == normalizeUrl(detailUrl) }
    }

    internal fun extractFields(root: Element, fields: Map<String, FieldSpec>, pageUrl: String): Map<String, String> =
        fields.mapValues { (_, spec) -> extractField(root, spec, pageUrl) }

    private fun extractField(root: Element, spec: FieldSpec, pageUrl: String): String {
        val candidates = if (spec.selector.isBlank()) listOf(root) else root.select(spec.selector)
        return candidates.firstNotNullOfOrNull { element ->
            val raw = when (spec.value) {
                FieldValue.TEXT -> element.text()
                FieldValue.OWN_TEXT -> element.ownText()
                FieldValue.ATTR -> {
                    val attributes = listOf(spec.attribute) + spec.fallbackAttributes
                    attributes.firstNotNullOfOrNull { attribute ->
                        element.attr(attribute).takeIf(String::isNotBlank)
                    }.orEmpty()
                }
            }
            val transformed = applyTransforms(raw, spec.transforms)
            transformed.takeIf(String::isNotBlank)
        }?.let { if (spec.resolveUrl) resolveUrl(pageUrl, it) else it }.orEmpty()
    }

    private fun applyTransforms(value: String, transforms: List<TransformSpec>): String {
        return transforms.fold(value.trim()) { current, transform ->
            when (transform.type) {
                TransformType.TRIM -> current.trim()
                TransformType.REMOVE_PREFIX -> current.removePrefix(transform.pattern).trim()
                TransformType.REPLACE -> current.replace(transform.pattern, transform.replacement)
                TransformType.REGEX_GROUP -> Regex(transform.pattern).find(current)
                    ?.groupValues?.getOrNull(transform.group).orEmpty().trim()
            }
        }
    }

    companion object {
        internal fun renderTemplate(template: String, variables: Map<String, String>): String {
            return Regex("\\{([A-Za-z][A-Za-z0-9]*)\\}").replace(template) { match ->
                variables[match.groupValues[1]]
                    ?: throw SourceEngineException("模板缺少变量: ${match.groupValues[1]}")
            }
        }

        internal fun resolveUrl(base: String, value: String): String {
            if (value.isBlank()) return ""
            val resolved = URI(base).resolve(value)
            if (resolved.scheme?.lowercase() !in setOf("http", "https")) {
                throw SourceEngineException("不支持的 URL 协议: ${resolved.scheme}")
            }
            return resolved.toASCIIString()
        }

        private fun normalizeUrl(url: String): String = url.trimEnd('/')
    }
}

class SourceEngineException(message: String) : Exception(message)
