package com.tingshu.app.data.model

import com.tingshu.app.data.source.SourceDefinition

/** 书籍 */
data class Book(
    val title: String,
    val author: String = "",
    val cover: String = "",
    val desc: String = "",
    val status: String = "",
    val detailUrl: String = "",
    val sourceCode: String = "",
    val sourceName: String = "",
    val source: SourceDefinition? = null,
)

/** 发现页分类保留站点原始分组，页面 URL 和 DOM 结构均由本地 V2 配置声明。 */
data class BookCategory(
    val id: String,
    val groupId: String,
    val groupName: String,
    val name: String,
    val firstPageUrl: String = "",
    val pageUrlTemplate: String = "",
    val responseId: String,
)

/** 章节 */
data class Episode(
    val title: String,
    val link: String = "",
)

/**
 * 可直接交给播放器的媒体请求。部分书源依赖 Referer、Cookie 或短时签名地址，
 * 因此解析结果必须连同请求上下文一起传递，不能只保留 URL。
 *
 * @author long
 */
data class ResolvedAudio(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val cookies: String = "",
    val expiresAtEpochMs: Long? = null,
    val contentType: String = "",
)

/** 书籍详情（含目录） */
data class BookDetail(
    val title: String,
    val cover: String = "",
    val author: String = "",
    val desc: String = "",
    val episodes: List<Episode> = emptyList(),
    val episodePageUrls: List<String> = emptyList(),
    val detailUrl: String = "",
    val source: SourceDefinition? = null,
)
