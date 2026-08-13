package com.tingshu.app.core.source.v2

import com.tingshu.app.core.network.HttpResponse
import com.tingshu.app.core.network.HttpTransport
import com.tingshu.app.data.source.RequestSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.jsoup.Jsoup

/** @author long */
class SourceEngineTest {
    private val source = SourceCatalogLoader.parse(fixture("fixtures/v2/catalog/qilin70.json")).sources.single()

    @Test
    fun resolvesRelativeAndParentUrls() {
        assertEquals(
            "https://m.70ts.com/uploads/a.jpg",
            SourceEngine.resolveUrl("https://m.70ts.com/tingshu/14096/", "/uploads/a.jpg"),
        )
        assertEquals(
            "https://m.70ts.com/tingshu/player.html",
            SourceEngine.resolveUrl("https://m.70ts.com/tingshu/14096/", "../player.html"),
        )
    }

    @Test
    fun rendersKnownTemplateVariables() {
        assertEquals(
            "/yousheng/dushi/3.html",
            SourceEngine.renderTemplate("/yousheng/dushi/{page}.html", mapOf("page" to "3")),
        )
    }

    @Test
    fun parsesSearchAndUsesCoverFallback() {
        val books = SourceEngine().parseBooks(
            fixture("fixtures/v2/html/search.html"),
            source.baseUrl,
            source.search.response,
            source,
        )

        assertEquals(1, books.size)
        assertEquals("四九城往事", books.single().title)
        assertEquals("https://m.70ts.com/uploads/cover.jpg", books.single().cover)
        assertEquals("https://m.70ts.com/tingshu/14096/", books.single().detailUrl)
    }

    @Test
    fun keepsLiveCategoryGroupsAndUsesTheirPageShapes() {
        val engine = SourceEngine()
        val categories = engine.categories(source)

        assertEquals(listOf("有声小说", "长篇评书", "排行榜"), categories.distinctBy { it.groupId }.map { it.groupName })
        assertEquals(3, categories.size)

        val storyteller = categories.first { it.name == "单田芳" }
        val storytellerBooks = engine.parseBooks(
            fixture("fixtures/v2/html/storyteller.html"),
            source.baseUrl,
            source.categoryResponses.getValue(storyteller.responseId),
            source,
        )
        assertEquals("北京时间", storytellerBooks.single().title)
        assertEquals("https://m.70ts.com/tingshu/4881/", storytellerBooks.single().detailUrl)

        val ranking = categories.first { it.name == "总点击" }
        val rankingBooks = engine.parseBooks(
            fixture("fixtures/v2/html/ranking.html"),
            source.baseUrl,
            source.categoryResponses.getValue(ranking.responseId),
            source,
        )
        assertEquals("凡人修仙传", rankingBooks.single().title)
        assertEquals("https://m.70ts.com/uploads/ranking.jpg", rankingBooks.single().cover)
    }

    @Test
    fun parsesDetailCoverAuthorEpisodesAndPagination() = kotlinx.coroutines.runBlocking {
        val transport = HttpTransport { request, _, _ -> fixtureResponse(request) }
        val detail = SourceEngine(transport).detail(
            com.tingshu.app.data.model.Book(
                title = "四九城往事",
                detailUrl = "https://m.70ts.com/tingshu/14096/",
                sourceCode = source.id,
                sourceName = source.name,
                source = source,
            ),
            source,
        )

        assertEquals("https://m.70ts.com/uploads/detail-cover.jpg", detail.cover)
        assertEquals("演播甲", detail.author)
        assertEquals(listOf("第1集", "第2集"), detail.episodes.map { it.title })
        assertTrue(detail.episodePageUrls.contains("https://m.70ts.com/tingshu/14096/p2.html"))
    }

    private fun fixtureResponse(request: RequestSpec): HttpResponse {
        val body = fixture("fixtures/v2/html/detail.html")
        return HttpResponse(200, emptyMap(), body, request.url)
    }

    private fun fixture(path: String): String =
        checkNotNull(javaClass.classLoader?.getResource(path)).readText()
}
