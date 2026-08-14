package com.tingshu.app.core.source.v2

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.tingshu.app.data.source.AudioStrategyType
import com.tingshu.app.data.source.FieldSpec
import com.tingshu.app.data.source.FieldValue
import com.tingshu.app.data.source.OperationSpec
import com.tingshu.app.data.source.RequestMethod
import com.tingshu.app.data.source.SourceCatalogV2
import com.tingshu.app.data.source.SourceDefinition
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

class SourceCatalogException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** @author long */
object SourceCatalogLoader {
    private const val LOCAL_CATALOG = "sources-v2.local.json"
    private const val SNAPSHOT_CATALOG = "sources-v2.snapshot.json"
    const val REMOTE_CATALOG_URL =
        "https://raw.githubusercontent.com/lonnnnnng/config01/refs/heads/main/book.json"
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
        .build()

    fun loadLocal(context: Context): SourceCatalogV2 {
        val json = context.assets.open(LOCAL_CATALOG).bufferedReader().use { it.readText() }
        return parse(json)
    }

    fun loadRemoteAndSaveSnapshot(context: Context): SourceCatalogV2 {
        val request = Request.Builder()
            .url(REMOTE_CATALOG_URL)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .build()
        val json = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw SourceCatalogException("在线书源请求失败: HTTP ${response.code}")
            response.body?.string().orEmpty().ifBlank { throw SourceCatalogException("在线书源内容为空") }
        }
        val catalog = parse(json)
        saveSnapshot(context, json)
        return catalog
    }

    fun loadSnapshot(context: Context): SourceCatalogV2? {
        val file = File(context.filesDir, SNAPSHOT_CATALOG)
        if (!file.isFile) return null
        return runCatching { parse(file.readText()) }.getOrNull()
    }

    private fun saveSnapshot(context: Context, json: String) {
        val target = File(context.filesDir, SNAPSHOT_CATALOG)
        val temporary = File(context.filesDir, "$SNAPSHOT_CATALOG.tmp")
        // 在线配置只有通过 V2 校验后才替换快照，下载中断或无效 JSON 不会破坏上一次可用配置。
        temporary.writeText(json)
        if (!temporary.renameTo(target)) {
            temporary.copyTo(target, overwrite = true)
            temporary.delete()
        }
    }

    internal fun parse(json: String): SourceCatalogV2 {
        val catalog = try {
            gson.fromJson(json, SourceCatalogV2::class.java)
        } catch (exception: JsonParseException) {
            throw SourceCatalogException("书源目录 JSON 格式错误: ${exception.message}", exception)
        } ?: throw SourceCatalogException("书源目录不能为空")
        validate(catalog)
        return catalog
    }

    internal fun validate(catalog: SourceCatalogV2) {
        requirePath(catalog.schemaVersion == 2, "schemaVersion", "仅支持版本 2")
        requirePath(catalog.sources.isNotEmpty(), "sources", "至少需要一个书源")
        val duplicatedIds = catalog.sources.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys
        requirePath(duplicatedIds.isEmpty(), "sources", "source id 重复: ${duplicatedIds.joinToString()}")
        catalog.sources.forEachIndexed { index, source -> validateSource(source, "sources[$index]") }
    }

    private fun validateSource(source: SourceDefinition, path: String) {
        requirePath(source.id.matches(Regex("[a-z][a-z0-9_-]*")), "$path.id", "必须是稳定的小写标识")
        requirePath(source.name.isNotBlank(), "$path.name", "不能为空")
        requirePath(isHttpUrl(source.baseUrl), "$path.baseUrl", "必须是 HTTP(S) URL")
        requirePath(source.legacyIds.none { it == source.id }, "$path.legacyIds", "不能包含当前 id")
        validateOperation(source.search, "$path.search", setOf("title", "detailUrl"))
        requirePath(source.categoryGroups.isNotEmpty(), "$path.categoryGroups", "至少配置一个分类分组")
        requirePath(source.categoryResponses.isNotEmpty(), "$path.categoryResponses", "至少配置一套分类响应规则")
        source.categoryResponses.forEach { (responseId, response) ->
            requirePath(responseId.isNotBlank(), "$path.categoryResponses", "响应规则 id 不能为空")
            validateResponse(response, "$path.categoryResponses.$responseId", setOf("title", "detailUrl"))
        }
        val categoryIds = mutableSetOf<String>()
        source.categoryGroups.forEachIndexed { groupIndex, group ->
            val groupPath = "$path.categoryGroups[$groupIndex]"
            requirePath(group.id.isNotBlank(), "$groupPath.id", "不能为空")
            requirePath(group.name.isNotBlank(), "$groupPath.name", "不能为空")
            requirePath(group.items.isNotEmpty(), "$groupPath.items", "至少配置一个分类")
            group.items.forEachIndexed { categoryIndex, category ->
                val categoryPath = "$groupPath.items[$categoryIndex]"
                requirePath(category.id.isNotBlank(), "$categoryPath.id", "不能为空")
                requirePath(categoryIds.add(category.id), "$categoryPath.id", "分类 id 不能重复")
                requirePath(category.name.isNotBlank(), "$categoryPath.name", "不能为空")
                requirePath(category.firstPageUrl.isNotBlank(), "$categoryPath.firstPageUrl", "不能为空")
                requirePath(category.responseId in source.categoryResponses, "$categoryPath.responseId", "必须引用已声明的响应规则")
                if (category.pageUrlTemplate.isNotBlank()) {
                    requirePath(category.pageUrlTemplate.contains("{page}"), "$categoryPath.pageUrlTemplate", "必须包含 {page}")
                }
            }
        }
        validateOperation(source.detail, "$path.detail", setOf("title", "cover"))
        validateRequest(source.episodes.request, "$path.episodes.request")
        validateResponse(source.episodes.response, "$path.episodes.response", setOf("title", "episodeUrl"))
        requirePath(source.episodes.pagination.listSelector.isNotBlank(), "$path.episodes.pagination.listSelector", "不能为空")
        validateField(source.episodes.pagination.url, "$path.episodes.pagination.url")
        requirePath(source.audio.strategies.isNotEmpty(), "$path.audio.strategies", "不能为空")
        source.audio.strategies.forEachIndexed { index, strategy ->
            if (strategy.type == AudioStrategyType.BUILT_IN) {
                requirePath(strategy.resolverId.isNotBlank(), "$path.audio.strategies[$index].resolverId", "内置策略必须指定 resolverId")
            }
        }
        requirePath(source.healthCheck.keyword.isNotBlank(), "$path.healthCheck.keyword", "不能为空")
        requirePath(isHttpUrl(source.healthCheck.episodeUrl), "$path.healthCheck.episodeUrl", "必须是 HTTP(S) URL")
    }

    private fun validateOperation(operation: OperationSpec, path: String, requiredFields: Set<String>) {
        validateRequest(operation.request, "$path.request")
        validateResponse(operation.response, "$path.response", requiredFields)
    }

    private fun validateRequest(request: com.tingshu.app.data.source.RequestSpec, path: String) {
        requirePath(request.url.isNotBlank(), "$path.url", "不能为空")
        if (request.method == RequestMethod.POST_FORM) {
            requirePath(request.form.isNotEmpty(), "$path.form", "POST_FORM 必须配置表单")
        }
    }

    private fun validateResponse(response: com.tingshu.app.data.source.ResponseSpec, path: String, requiredFields: Set<String>) {
        if (requiredFields.contains("detailUrl") || requiredFields.contains("episodeUrl")) {
            requirePath(response.list.selector.isNotBlank(), "$path.list.selector", "列表响应必须配置选择器")
        }
        requiredFields.forEach { field -> requirePath(field in response.fields, "$path.fields.$field", "缺少必需字段") }
        response.fields.forEach { (name, spec) -> validateField(spec, "$path.fields.$name") }
    }

    private fun validateField(field: FieldSpec, path: String) {
        if (field.value == FieldValue.ATTR) {
            requirePath(field.attribute.isNotBlank() || field.fallbackAttributes.isNotEmpty(), "$path.attribute", "ATTR 必须指定属性或回退属性")
        }
    }

    private fun isHttpUrl(value: String): Boolean = runCatching {
        URI(value).scheme?.lowercase() in setOf("http", "https") && URI(value).host != null
    }.getOrDefault(false)

    private fun requirePath(condition: Boolean, path: String, message: String) {
        if (!condition) throw SourceCatalogException("$path: $message")
    }
}
