package com.tingshu.app.core.source

import com.tingshu.app.core.source.v2.SourceCatalogLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** @author long */
class SourceRepositoryTest {
    private val catalog = SourceCatalogLoader.parse(fixture("fixtures/v2/catalog/qilin70.json"))

    @Test
    fun prefersRemoteCatalogWhenItPassesValidation() {
        val selection = selectCatalog(Result.success(catalog), snapshot = null) {
            error("远程配置可用时不应读取内置目录")
        }

        assertEquals(SourceCatalogOrigin.REMOTE, selection.origin)
        assertEquals("qilin70", selection.catalog.sources.single().id)
    }

    @Test
    fun fallsBackToSnapshotBeforeBundledCatalog() {
        val selection = selectCatalog(Result.failure(IllegalStateException("offline")), snapshot = catalog) {
            error("存在有效快照时不应读取内置目录")
        }

        assertEquals(SourceCatalogOrigin.SNAPSHOT, selection.origin)
    }

    @Test
    fun keepsAvailabilityCacheOnlyWithinTtl() {
        val value = encodeAvailabilityCacheValue(BookPlaybackAvailability.UNSUPPORTED, checkedAtEpochMs = 1_000L)

        assertEquals(
            BookPlaybackAvailability.UNSUPPORTED,
            decodeAvailabilityCacheValue(value, nowEpochMs = 1_500L, ttlMs = 1_000L),
        )
        assertNull(decodeAvailabilityCacheValue(value, nowEpochMs = 2_001L, ttlMs = 1_000L))
        assertNull(decodeAvailabilityCacheValue("broken", nowEpochMs = 1_500L, ttlMs = 1_000L))
    }

    private fun fixture(path: String): String =
        checkNotNull(javaClass.classLoader?.getResource(path)).readText()
}
