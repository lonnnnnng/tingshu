package com.tingshu.app.core.source

import android.content.Context
import com.tingshu.app.data.model.Book
import com.tingshu.app.data.model.BookDetail
import com.tingshu.app.data.model.BookCategory
import com.tingshu.app.data.model.WebSource
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 统一管理书源配置和运行时书源列表，避免各页面各自创建服务后出现配置不一致。
 *
 * @author long
 */
class SourceRepository(context: Context) {

    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val service = WebSourceService()

    private val _configUrl = MutableStateFlow(
        preferences.getString(KEY_CONFIG_URL, DEFAULT_CONFIG_URL) ?: DEFAULT_CONFIG_URL
    )
    val configUrl: StateFlow<String> = _configUrl.asStateFlow()

    private val _sources = MutableStateFlow<List<WebSource>>(emptyList())
    val sources: StateFlow<List<WebSource>> = _sources.asStateFlow()

    private val _enabledSourceCodes = MutableStateFlow(
        preferences.getStringSet(KEY_ENABLED_SOURCE_CODES, null)?.toSet().orEmpty()
    )
    val enabledSourceCodes: StateFlow<Set<String>> = _enabledSourceCodes.asStateFlow()

    private val _defaultSourceCode = MutableStateFlow(
        preferences.getString(KEY_DEFAULT_SOURCE_CODE, "").orEmpty()
    )
    val defaultSourceCode: StateFlow<String> = _defaultSourceCode.asStateFlow()

    fun updateConfigUrl(url: String) {
        _configUrl.value = url
        preferences.edit().putString(KEY_CONFIG_URL, url).apply()
        // 地址变化后必须丢弃旧缓存，下一次搜索才不会继续使用旧配置。
        _sources.value = emptyList()
    }

    suspend fun loadSources(force: Boolean = false): List<WebSource> {
        if (!force && _sources.value.isNotEmpty()) return _sources.value
        return service.loadSources(_configUrl.value).let { remoteSources ->
            // 公共版权书库作为稳定播放基准随 App 发布，远程中文书源仍可独立更新和启停。
            (remoteSources + BUILT_IN_PUBLIC_SOURCE).distinctBy { it.code }
        }.also { loaded ->
            _sources.value = loaded
            reconcilePreferences(loaded)
        }
    }

    suspend fun searchAll(keyword: String): List<Book> {
        val currentSources = loadSources().filter { it.code in _enabledSourceCodes.value }
        return service.searchAll(currentSources, keyword)
    }

    fun setSourceEnabled(code: String, enabled: Boolean) {
        val next = _enabledSourceCodes.value.toMutableSet().apply {
            if (enabled) add(code) else remove(code)
        }
        // 至少保留一个可用源，避免发现页进入无法恢复的空配置状态。
        if (next.isEmpty() && _sources.value.isNotEmpty()) return
        _enabledSourceCodes.value = next
        preferences.edit().putStringSet(KEY_ENABLED_SOURCE_CODES, next).apply()
        if (_defaultSourceCode.value !in next) {
            setDefaultSource(next.firstOrNull().orEmpty())
        }
    }

    fun setDefaultSource(code: String) {
        if (code.isBlank()) return
        if (code !in _enabledSourceCodes.value) setSourceEnabled(code, true)
        _defaultSourceCode.value = code
        preferences.edit().putString(KEY_DEFAULT_SOURCE_CODE, code).apply()
    }

    suspend fun fetchDetail(book: Book): BookDetail {
        val resolvedSource = book.source ?: findSource(book.sourceCode, book.sourceName)
            ?: throw IllegalStateException("找不到书籍对应的书源，请刷新书源后重试")
        return service.fetchDetail(book.copy(source = resolvedSource))
    }

    suspend fun fetchRemainingEpisodes(detail: BookDetail) = service.fetchEpisodePages(detail)

    /** 历史续播必须拿到完整目录，才能按章节 URL 精确恢复，而不是误播第一页。 */
    suspend fun fetchCompleteDetail(book: Book): BookDetail {
        val initial = fetchDetail(book)
        if (initial.episodePageUrls.isEmpty()) return initial
        val remaining = fetchRemainingEpisodes(initial)
        return initial.copy(
            episodes = (initial.episodes + remaining).distinctBy { it.link.ifBlank { it.title } },
        )
    }

    suspend fun getDefaultSource(): WebSource {
        val loaded = loadSources()
        return loaded.firstOrNull { it.code == _defaultSourceCode.value }
            ?: loaded.firstOrNull { it.code in _enabledSourceCodes.value }
            ?: throw IllegalStateException("没有可用书源")
    }

    fun getCategories(source: WebSource): List<BookCategory> = service.getCategories(source)

    suspend fun fetchCategory(source: WebSource, category: BookCategory, page: Int = 1): List<Book> {
        return service.fetchCategory(source, category, page)
    }

    suspend fun findSource(code: String, name: String): WebSource? {
        val currentSources = loadSources()
        return currentSources.firstOrNull { code.isNotBlank() && it.code == code }
            ?: currentSources.firstOrNull { name.isNotBlank() && it.name == name }
    }

    private fun reconcilePreferences(loaded: List<WebSource>) {
        val availableCodes = loaded.map { it.code }.filter { it.isNotBlank() }.toSet()
        if (availableCodes.isEmpty()) return
        val enabled = _enabledSourceCodes.value.intersect(availableCodes).ifEmpty { availableCodes }
        _enabledSourceCodes.value = enabled
        preferences.edit().putStringSet(KEY_ENABLED_SOURCE_CODES, enabled).apply()
        if (_defaultSourceCode.value !in enabled) setDefaultSource(enabled.first())
    }

    companion object {
        const val DEFAULT_CONFIG_URL =
            "https://raw.githubusercontent.com/lonnnnnng/config01/refs/heads/main/book.json"

        private const val PREFERENCES_NAME = "source_preferences"
        private const val KEY_CONFIG_URL = "config_url"
        private const val KEY_ENABLED_SOURCE_CODES = "enabled_source_codes"
        private const val KEY_DEFAULT_SOURCE_CODE = "default_source_code"

        val BUILT_IN_PUBLIC_SOURCE = WebSource(
            name = "公共版权书库",
            code = "librivox",
            version = 20260813,
            baseUrl = "https://librivox.org",
            supportSearch = true,
            categoryTitlesJson = Gson().toJson(listOf("最新作品", "小说", "儿童文学")),
            categoryPageCommonJson = Gson().toJson(
                listOf(
                    "https://librivox.org/api/feed/audiobooks?format=json&extended=1&coverart=1&limit=20&offset={offset}",
                    "https://librivox.org/api/feed/audiobooks?format=json&extended=1&coverart=1&genre=Fiction&limit=20&offset={offset}",
                    "https://librivox.org/api/feed/audiobooks?format=json&extended=1&coverart=1&genre=Children&limit=20&offset={offset}",
                ),
            ),
        )
    }
}
