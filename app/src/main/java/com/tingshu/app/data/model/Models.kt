package com.tingshu.app.data.model

import com.google.gson.annotations.SerializedName

/** 书源规则模型（兼容原 app 的 book.json 格式） */
data class WebSource(
    val name: String = "",
    val code: String = "",
    val version: Long = 0,
    @SerializedName("serialnumber") val serialNumber: Int = 0,
    @SerializedName("isCustom") val isCustom: Boolean = false,
    val baseUrl: String = "",
    @SerializedName("userAgent") val userAgent: String = "",
    @SerializedName("appVer") val appVer: Int = 1,
    @SerializedName("isUseWebViewReq") val isUseWebViewReq: Boolean = false,
    @SerializedName("isUseWebViewReqSearch") val isUseWebViewReqSearch: Boolean = false,
    @SerializedName("supportSearch") val supportSearch: Boolean = false,
    @SerializedName("reqCharset") val reqCharset: String = "",
    @SerializedName("htmlCharset") val htmlCharset: String = "",
    @SerializedName("reqType") val reqType: String = "get",
    @SerializedName("searchUrl") val searchUrl: String = "",
    @SerializedName("searchPostData") val searchPostData: String = "",
    // 搜索规则
    @SerializedName("ruleSearchList") val ruleSearchList: String = "",
    @SerializedName("ruleSearchLink") val ruleSearchLink: String = "",
    @SerializedName("searchLinkPrefix") val searchLinkPrefix: String = "",
    @SerializedName("ruleSearchTitle") val ruleSearchTitle: String = "",
    @SerializedName("ruleSearchCover") val ruleSearchCover: String = "",
    @SerializedName("searchCoverPrefix") val searchCoverPrefix: String = "",
    @SerializedName("ruleSearchAuthor") val ruleSearchAuthor: String = "",
    @SerializedName("ruleSearchDesc") val ruleSearchDesc: String = "",
    @SerializedName("ruleSearchStatus") val ruleSearchStatus: String = "",
    // 分类规则
    @SerializedName("categoryTitlesJson") val categoryTitlesJson: String = "",
    @SerializedName("categoryPageOneJson") val categoryPageOneJson: String = "",
    @SerializedName("categoryPageCommonJson") val categoryPageCommonJson: String = "",
    @SerializedName("ruleCategoryList") val ruleCategoryList: String = "",
    @SerializedName("ruleCategoryLink") val ruleCategoryLink: String = "",
    @SerializedName("categoryLinkPrefix") val categoryLinkPrefix: String = "",
    @SerializedName("ruleCategoryTitle") val ruleCategoryTitle: String = "",
    @SerializedName("ruleCategoryAuthor") val ruleCategoryAuthor: String = "",
    @SerializedName("ruleCategoryDesc") val ruleCategoryDesc: String = "",
    @SerializedName("ruleCategoryStatus") val ruleCategoryStatus: String = "",
    @SerializedName("ruleCategoryCover") val ruleCategoryCover: String = "",
    @SerializedName("categoryCoverPrefix") val categoryCoverPrefix: String = "",
    // 书籍详情规则
    @SerializedName("ruleSeasonTitle") val ruleSeasonTitle: String = "",
    @SerializedName("ruleSeasonCover") val ruleSeasonCover: String = "",
    @SerializedName("ruleSeasonCoverPrefix") val ruleSeasonCoverPrefix: String = "",
    @SerializedName("ruleSeasonInfoList") val ruleSeasonInfoList: String = "",
    @SerializedName("ruleSeasonDesc") val ruleSeasonDesc: String = "",
    // 章节/目录规则
    @SerializedName("ruleEpisodeList") val ruleEpisodeList: String = "",
    @SerializedName("ruleEpisodeLink") val ruleEpisodeLink: String = "",
    @SerializedName("ruleEpisodeLinkPrefix") val ruleEpisodeLinkPrefix: String = "",
    @SerializedName("ruleEpisodeName") val ruleEpisodeName: String = "",
    @SerializedName("ruleEpisodePagesList") val ruleEpisodePagesList: String = "",
    @SerializedName("ruleEpisodePagesName") val ruleEpisodePagesName: String = "",
    @SerializedName("ruleEpisodePagesLink") val ruleEpisodePagesLink: String = "",
    @SerializedName("ruleEpisodePagesLinkPrefix") val ruleEpisodePagesLinkPrefix: String = "",
    // 播放
    @SerializedName("ruleGetHtmlAudio") val ruleGetHtmlAudio: String = "",
)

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
    val source: WebSource? = null,
)

/** 发现页分类由书源配置生成，页面 URL 使用显式模板解析。 */
data class BookCategory(
    val id: String,
    val name: String,
    val firstPageUrl: String = "",
    val pageUrlTemplate: String,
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
    val source: WebSource? = null,
)
