package com.tingshu.app.core.source.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** @author long */
class SourceCatalogLoaderTest {
    @Test
    fun parsesSingleQilinSourceAndLegacyId() {
        val catalog = SourceCatalogLoader.parse(fixture("fixtures/v2/catalog/qilin70.json"))

        assertEquals(2, catalog.schemaVersion)
        assertEquals(listOf("qilin70"), catalog.sources.map { it.id })
        assertTrue(catalog.sources.single().matchesSourceId("70ts"))
        assertEquals(listOf("有声小说", "长篇评书", "排行榜"), catalog.sources.single().categoryGroups.map { it.name })
    }

    @Test
    fun rejectsDuplicateSourceIdWithPath() {
        val exception = runCatching {
            SourceCatalogLoader.parse(fixture("fixtures/v2/catalog/duplicate-id.json"))
        }.exceptionOrNull()

        assertTrue(exception is SourceCatalogException)
        assertTrue(exception?.message.orEmpty().contains("sources"))
        assertTrue(exception?.message.orEmpty().contains("重复"))
    }

    private fun fixture(path: String): String =
        checkNotNull(javaClass.classLoader?.getResource(path)).readText()
}
