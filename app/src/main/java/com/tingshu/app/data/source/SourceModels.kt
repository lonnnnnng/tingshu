package com.tingshu.app.data.source

/**
 * 书源 V2 顶层目录。远程目录以后也必须先反序列化为此模型并通过语义校验，
 * 书源配置本身不具备执行脚本或加载任意 Android 类的能力。
 *
 * @author long
 */
data class SourceCatalogV2(
    val schemaVersion: Int = 0,
    val updatedAt: String = "",
    val sources: List<SourceDefinition> = emptyList(),
)

data class SourceDefinition(
    val id: String = "",
    val legacyIds: List<String> = emptyList(),
    val name: String = "",
    val baseUrl: String = "",
    val enabledByDefault: Boolean = true,
    val network: NetworkSpec = NetworkSpec(),
    val search: OperationSpec = OperationSpec(),
    val categoryGroups: List<CategoryGroupSpec> = emptyList(),
    val categoryResponses: Map<String, ResponseSpec> = emptyMap(),
    val detail: OperationSpec = OperationSpec(),
    val episodes: EpisodesSpec = EpisodesSpec(),
    val audio: AudioSpec = AudioSpec(),
    val healthCheck: HealthCheckSpec = HealthCheckSpec(),
) {
    fun matchesSourceId(value: String): Boolean = value == id || value in legacyIds
}

data class NetworkSpec(
    val userAgent: String = "",
    val headers: Map<String, String> = emptyMap(),
    val timeoutMs: Long = 20_000,
)

data class OperationSpec(
    val request: RequestSpec = RequestSpec(),
    val response: ResponseSpec = ResponseSpec(),
)

data class RequestSpec(
    val method: RequestMethod = RequestMethod.GET,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val form: Map<String, String> = emptyMap(),
    val charset: String = "UTF-8",
    val renderMode: RenderMode = RenderMode.HTTP,
)

enum class RequestMethod { GET, POST_FORM }
enum class RenderMode { HTTP, WEBVIEW }

data class ResponseSpec(
    val format: ResponseFormat = ResponseFormat.HTML,
    val list: ListSpec = ListSpec(),
    val fields: Map<String, FieldSpec> = emptyMap(),
)

enum class ResponseFormat { HTML }

data class ListSpec(val selector: String = "")

data class FieldSpec(
    val selector: String = "",
    val value: FieldValue = FieldValue.TEXT,
    val attribute: String = "",
    val fallbackAttributes: List<String> = emptyList(),
    val resolveUrl: Boolean = false,
    val transforms: List<TransformSpec> = emptyList(),
)

enum class FieldValue { TEXT, OWN_TEXT, ATTR }

data class TransformSpec(
    val type: TransformType = TransformType.TRIM,
    val pattern: String = "",
    val replacement: String = "",
    val group: Int = 0,
)

enum class TransformType { TRIM, REMOVE_PREFIX, REPLACE, REGEX_GROUP }

data class CategoryGroupSpec(
    val id: String = "",
    val name: String = "",
    val items: List<CategorySpec> = emptyList(),
)

data class CategorySpec(
    val id: String = "",
    val name: String = "",
    val firstPageUrl: String = "",
    val pageUrlTemplate: String = "",
    val responseId: String = "",
)

data class EpisodesSpec(
    val request: RequestSpec = RequestSpec(),
    val response: ResponseSpec = ResponseSpec(),
    val pagination: PaginationSpec = PaginationSpec(),
)

data class PaginationSpec(
    val listSelector: String = "",
    val url: FieldSpec = FieldSpec(),
)

data class AudioSpec(val strategies: List<AudioStrategySpec> = emptyList())

data class AudioStrategySpec(
    val type: AudioStrategyType = AudioStrategyType.DIRECT_MEDIA,
    val resolverId: String = "",
    val timeoutMs: Long = 15_000,
)

enum class AudioStrategyType { DIRECT_MEDIA, HTML_MEDIA_TAG, BUILT_IN, WEBVIEW_MEDIA_CAPTURE }

data class HealthCheckSpec(
    val keyword: String = "",
    val expectedTitleContains: String = "",
    val detailUrl: String = "",
    val episodeUrl: String = "",
    val requireEpisodes: Boolean = true,
    val requirePlayableAudio: Boolean = true,
)
