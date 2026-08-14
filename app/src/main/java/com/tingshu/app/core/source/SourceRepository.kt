package com.tingshu.app.core.source

import android.content.Context
import com.tingshu.app.core.network.OkHttpTransport
import com.tingshu.app.core.source.v2.SourceCatalogLoader
import com.tingshu.app.core.source.v2.SourceEngine
import com.tingshu.app.core.source.v2.Qilin70AudioResolver
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookCategory
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.source.SourceDefinition
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * V2 书源仓库优先读取 GitHub 在线目录；只有网络或配置校验失败时才回退最近成功快照和 APK 内置目录。
 * Room 仍沿用 sourceCode 字段名，但字段值统一写稳定 V2 id，并兼容旧值 70ts。
 *
 * @author long
 */
class SourceRepository(private val context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val availabilityPreferences = context.getSharedPreferences(AVAILABILITY_PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val engine = SourceEngine()
    private val qilin70AudioResolver = Qilin70AudioResolver(OkHttpTransport())
    private val availabilityScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val availabilitySemaphore = Semaphore(MAX_AVAILABILITY_PROBES)
    private val availabilityChecks = ConcurrentHashMap.newKeySet<String>()

    private val _sources = MutableStateFlow<List<SourceDefinition>>(emptyList())
    val sources: StateFlow<List<SourceDefinition>> = _sources.asStateFlow()

    private val _catalogOrigin = MutableStateFlow(SourceCatalogOrigin.LOCAL)
    val catalogOrigin: StateFlow<SourceCatalogOrigin> = _catalogOrigin.asStateFlow()

    private val _enabledSourceCodes = MutableStateFlow(
        preferences.getStringSet(KEY_ENABLED_SOURCE_CODES, null)?.toSet().orEmpty()
    )
    val enabledSourceCodes: StateFlow<Set<String>> = _enabledSourceCodes.asStateFlow()

    private val _defaultSourceCode = MutableStateFlow(
        preferences.getString(KEY_DEFAULT_SOURCE_CODE, "").orEmpty()
    )
    val defaultSourceCode: StateFlow<String> = _defaultSourceCode.asStateFlow()

    private val _unsupportedBookUrls = MutableStateFlow(loadCachedUnsupportedBookUrls())
    val unsupportedBookUrls: StateFlow<Set<String>> = _unsupportedBookUrls.asStateFlow()

    suspend fun loadSources(force: Boolean = false): List<SourceDefinition> {
        if (!force && _sources.value.isNotEmpty()) return _sources.value
        val (loaded, origin) = withContext(Dispatchers.IO) {
            val remote = runCatching { SourceCatalogLoader.loadRemoteAndSaveSnapshot(context) }
            remote.exceptionOrNull()?.let { android.util.Log.w("TingShu", "remote catalog failed: ${it.message}") }
            selectCatalog(
                remote = remote,
                snapshot = SourceCatalogLoader.loadSnapshot(context),
                local = { SourceCatalogLoader.loadLocal(context) },
            ).let { it.catalog.sources to it.origin }
        }
        _sources.value = loaded
        _catalogOrigin.value = origin
        reconcilePreferences(loaded)
        return loaded
    }

    suspend fun searchAll(keyword: String): List<Book> = supervisorScope {
        val books = loadSources()
            .filter { it.id in _enabledSourceCodes.value }
            .map { source ->
                async {
                    runCatching { engine.search(source, keyword) }
                        .onFailure { android.util.Log.w("TingShu", "search failed source=${source.id}: ${it.message}") }
                        .getOrDefault(emptyList())
                }
            }
            .awaitAll()
            .flatten()
        scheduleAvailabilityChecks(books)
        filterKnownUnsupported(books)
    }

    fun setSourceEnabled(id: String, enabled: Boolean) {
        val next = _enabledSourceCodes.value.toMutableSet().apply {
            if (enabled) add(id) else remove(id)
        }
        // 发现页依赖默认源，管理页不能关闭最后一个源后留下无法恢复的空状态。
        if (next.isEmpty() && _sources.value.isNotEmpty()) return
        _enabledSourceCodes.value = next
        preferences.edit().putStringSet(KEY_ENABLED_SOURCE_CODES, next).apply()
        if (_defaultSourceCode.value !in next) setDefaultSource(next.firstOrNull().orEmpty())
    }

    fun setDefaultSource(id: String) {
        if (id.isBlank()) return
        if (id !in _enabledSourceCodes.value) setSourceEnabled(id, true)
        _defaultSourceCode.value = id
        preferences.edit().putString(KEY_DEFAULT_SOURCE_CODE, id).apply()
    }

    suspend fun fetchDetail(book: Book): BookDetail {
        val source = book.source ?: findSource(book.sourceCode, book.sourceName)
            ?: throw IllegalStateException("找不到书籍对应的 V2 书源，请刷新后重试")
        return engine.detail(book.copy(source = source), source)
    }

    suspend fun fetchRemainingEpisodes(detail: BookDetail) = engine.episodePages(detail)

    suspend fun fetchEpisodePage(detail: BookDetail, pageIndex: Int): List<com.tingshu.app.data.model.Episode> {
        if (pageIndex == 0 && detail.episodes.isNotEmpty()) return detail.episodes
        val pageUrl = detail.episodePageUrls.getOrNull(pageIndex - 1)
            ?: detail.detailUrl.takeIf { pageIndex == 0 }
            ?: throw IllegalArgumentException("目录分页不存在: ${pageIndex + 1}")
        return engine.episodePage(detail, pageUrl)
    }

    suspend fun fetchCompleteDetail(book: Book): BookDetail {
        val initial = fetchDetail(book)
        val remaining = fetchRemainingEpisodes(initial)
        return initial.copy(
            episodes = (initial.episodes + remaining).distinctBy { it.link.ifBlank { it.title } },
        )
    }

    suspend fun getDefaultSource(): SourceDefinition {
        val loaded = loadSources()
        return loaded.firstOrNull { it.id == _defaultSourceCode.value }
            ?: loaded.firstOrNull { it.id in _enabledSourceCodes.value }
            ?: throw IllegalStateException("没有可用书源")
    }

    fun getCategories(source: SourceDefinition): List<BookCategory> = engine.categories(source)

    suspend fun fetchCategory(source: SourceDefinition, category: BookCategory, page: Int = 1): List<Book> {
        val books = engine.category(source, category, page)
        scheduleAvailabilityChecks(books)
        // 发现页需要知道站点是否真的返回了数据，过滤统一由 unsupportedBookUrls 驱动，才能在整页失效时继续补下一页。
        return books
    }

    suspend fun findSource(id: String, name: String): SourceDefinition? {
        val loaded = loadSources()
        return loaded.firstOrNull { id.isNotBlank() && it.matchesSourceId(id) }
            ?: loaded.firstOrNull { name.isNotBlank() && it.name == name }
    }

    private fun reconcilePreferences(loaded: List<SourceDefinition>) {
        val available = loaded.map { it.id }.toSet()
        if (available.isEmpty()) return
        val migratedEnabled = _enabledSourceCodes.value.mapNotNull { saved ->
            loaded.firstOrNull { it.matchesSourceId(saved) }?.id
        }.toSet()
        val enabled = migratedEnabled.ifEmpty {
            loaded.filter(SourceDefinition::enabledByDefault).map { it.id }.toSet().ifEmpty { available }
        }
        _enabledSourceCodes.value = enabled
        preferences.edit().putStringSet(KEY_ENABLED_SOURCE_CODES, enabled).apply()

        val defaultId = loaded.firstOrNull { it.matchesSourceId(_defaultSourceCode.value) }?.id
            ?.takeIf { it in enabled }
            ?: enabled.first()
        _defaultSourceCode.value = defaultId
        preferences.edit().putString(KEY_DEFAULT_SOURCE_CODE, defaultId).apply()
    }

    private fun filterKnownUnsupported(books: List<Book>): List<Book> {
        val unsupported = _unsupportedBookUrls.value
        return books.filterNot { it.detailUrl in unsupported }
    }

    private fun scheduleAvailabilityChecks(books: List<Book>) {
        books.asSequence()
            .filter { book ->
                val source = book.source
                source != null && source.matchesSourceId(QILIN70_SOURCE_ID) && book.detailUrl.isNotBlank()
            }
            .forEach { book ->
                when (readCachedAvailability(book.detailUrl)) {
                    BookPlaybackAvailability.UNSUPPORTED -> markUnsupported(book.detailUrl)
                    BookPlaybackAvailability.PLAYABLE -> _unsupportedBookUrls.update { it - book.detailUrl }
                    null -> scheduleAvailabilityCheck(book)
                }
            }
    }

    private fun scheduleAvailabilityCheck(book: Book) {
        if (!availabilityChecks.add(book.detailUrl)) return
        availabilityScope.launch {
            try {
                availabilitySemaphore.withPermit {
                    val availability = probeBookAvailability(book)
                    if (availability != null) cacheAvailability(book.detailUrl, availability)
                }
            } finally {
                availabilityChecks.remove(book.detailUrl)
            }
        }
    }

    private suspend fun probeBookAvailability(book: Book): BookPlaybackAvailability? {
        val source = book.source ?: return null
        return runCatching {
            // 列表 HTML 不含媒体提供方，只探测首章即可识别整本书使用的失效播放线路。
            val firstEpisode = engine.detail(book, source).episodes.firstOrNull() ?: return null
            val audio = qilin70AudioResolver.resolve(firstEpisode.link, source)
            if (Qilin70AudioResolver.isUnsupportedQingtingRedirect(audio.url)) {
                BookPlaybackAvailability.UNSUPPORTED
            } else {
                BookPlaybackAvailability.PLAYABLE
            }
        }.onFailure {
            android.util.Log.w("TingShu", "availability probe failed book=${book.detailUrl}: ${it.message}")
        }.getOrNull()
    }

    private fun cacheAvailability(url: String, availability: BookPlaybackAvailability) {
        availabilityPreferences.edit()
            .putString(url, encodeAvailabilityCacheValue(availability, System.currentTimeMillis()))
            .apply()
        if (availability == BookPlaybackAvailability.UNSUPPORTED) {
            markUnsupported(url)
        } else {
            _unsupportedBookUrls.update { it - url }
        }
    }

    private fun markUnsupported(url: String) {
        _unsupportedBookUrls.update { it + url }
    }

    private fun readCachedAvailability(url: String): BookPlaybackAvailability? {
        val value = availabilityPreferences.getString(url, null) ?: return null
        return decodeAvailabilityCacheValue(value, System.currentTimeMillis(), AVAILABILITY_CACHE_TTL_MS)
            ?: run {
                availabilityPreferences.edit().remove(url).apply()
                _unsupportedBookUrls.update { it - url }
                null
            }
    }

    private fun loadCachedUnsupportedBookUrls(): Set<String> {
        val now = System.currentTimeMillis()
        val expired = mutableListOf<String>()
        val unsupported = availabilityPreferences.all.mapNotNull { (url, value) ->
            val availability = decodeAvailabilityCacheValue(value as? String, now, AVAILABILITY_CACHE_TTL_MS)
            if (availability == null) expired += url
            url.takeIf { availability == BookPlaybackAvailability.UNSUPPORTED }
        }.toSet()
        if (expired.isNotEmpty()) availabilityPreferences.edit().apply {
            expired.forEach(::remove)
        }.apply()
        return unsupported
    }

    private companion object {
        const val PREFERENCES_NAME = "source_preferences"
        // v2 使用可解析含竖线的蜻蜓 URL，隔离旧版本曾写入的错误 PLAYABLE 判定。
        const val AVAILABILITY_PREFERENCES_NAME = "book_playback_availability_v2"
        const val KEY_ENABLED_SOURCE_CODES = "enabled_source_codes"
        const val KEY_DEFAULT_SOURCE_CODE = "default_source_code"
        const val QILIN70_SOURCE_ID = "qilin70"
        const val MAX_AVAILABILITY_PROBES = 4
        const val AVAILABILITY_CACHE_TTL_MS = 24 * 60 * 60 * 1_000L
    }
}

internal enum class BookPlaybackAvailability { PLAYABLE, UNSUPPORTED }

internal fun encodeAvailabilityCacheValue(availability: BookPlaybackAvailability, checkedAtEpochMs: Long): String =
    "${availability.name}|$checkedAtEpochMs"

internal fun decodeAvailabilityCacheValue(
    value: String?,
    nowEpochMs: Long,
    ttlMs: Long,
): BookPlaybackAvailability? {
    val parts = value?.split('|', limit = 2) ?: return null
    val availability = parts.getOrNull(0)?.let { runCatching { BookPlaybackAvailability.valueOf(it) }.getOrNull() }
        ?: return null
    val checkedAt = parts.getOrNull(1)?.toLongOrNull() ?: return null
    return availability.takeIf { nowEpochMs >= checkedAt && nowEpochMs - checkedAt <= ttlMs }
}

enum class SourceCatalogOrigin { REMOTE, SNAPSHOT, LOCAL }

internal data class CatalogSelection(
    val catalog: com.tingshu.app.data.source.SourceCatalogV2,
    val origin: SourceCatalogOrigin,
)

internal fun selectCatalog(
    remote: Result<com.tingshu.app.data.source.SourceCatalogV2>,
    snapshot: com.tingshu.app.data.source.SourceCatalogV2?,
    local: () -> com.tingshu.app.data.source.SourceCatalogV2,
): CatalogSelection {
    remote.getOrNull()?.let { return CatalogSelection(it, SourceCatalogOrigin.REMOTE) }
    snapshot?.let { return CatalogSelection(it, SourceCatalogOrigin.SNAPSHOT) }
    return CatalogSelection(local(), SourceCatalogOrigin.LOCAL)
}
