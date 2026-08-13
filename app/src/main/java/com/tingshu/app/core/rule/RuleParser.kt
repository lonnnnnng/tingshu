package com.tingshu.app.core.rule

import org.jsoup.nodes.Element
import org.jsoup.select.Elements

/**
 * 书源规则引擎：解析并执行 `class.book-li.0@tag.a.0@href` 形式的规则表达式
 *
 * 规则语法（兼容原 app book.json）：
 * - 选择器段：`class.xxx` / `id.xxx` / `tag.xxx`，可级联如 `class.a.0@tag.b`
 * - 索引：`段.数字`（0 起，负数表示从末尾）
 * - 属性提取：`@text` / `@ownText` / `@href` / `@src` / `@value` / 任意属性名
 * - 特殊段：`text`（取 ownText）、`value`（取 value 属性）
 */
object RuleParser {

    /**
     * 从根元素集合执行规则，返回匹配的元素列表
     * 例：ruleSearchList = "class.book-li" -> 所有 .book-li 元素
     */
    fun selectElements(root: Element, rule: String): Elements {
        if (rule.isBlank()) return Elements()
        // 列表规则的每个 @ 段都是选择器，例如 `.jump-list@tag.option`，不能丢弃末段。
        val segments = rule.split("@")
        var current: Elements = Elements(root)
        for (seg in segments) {
            if (seg.isBlank()) continue
            val (selector, index) = parseSelector(seg)
            val selected = Elements()
            for (el in current) {
                selected.addAll(el.select(selector))
            }
            current = if (index != null) {
                Elements(applyIndex(selected, index))
            } else {
                selected
            }
        }
        return current
    }

    /**
     * 从单个元素提取字符串（规则的最后一段是 @属性 提取）
     * 例：ruleSearchTitle = "class.book-title.0@text"
     */
    fun parseString(element: Element?, rule: String): String {
        if (element == null || rule.isBlank()) return ""
        if (!rule.contains('@')) {
            if (rule in DIRECT_VALUE_RULES) return extractAttr(element, rule).trim()
            // 无 @，整段作为选择器取文本
            val el = selectFirst(element, rule) ?: return ""
            return el.text().trim()
        }
        val idx = rule.lastIndexOf('@')
        val selectPart = rule.substring(0, idx)
        val attrPart = rule.substring(idx + 1)
        val target = if (selectPart.isBlank()) element else selectFirst(element, selectPart)
        if (target == null) return ""
        return extractAttr(target, attrPart).trim()
    }

    /**
     * 从元素列表中的每个元素提取一个字符串（用于列表规则）
     */
    fun parseList(root: Element, listRule: String, fieldRule: String): List<String> {
        val items = selectElements(root, listRule)
        return items.map { parseString(it, fieldRule) }.filter { it.isNotEmpty() }
    }

    /** 解析单个选择器段，返回 (CSS选择器, 索引) */
    private fun parseSelector(seg: String): Pair<String, Int?> {
        val trimmed = seg.trim()
        var selector: String
        var index: Int? = null
        // 检查是否有 .数字 结尾（索引）
        val idxMatch = Regex("""\.(-?\d+)$""").find(trimmed)
        val body = if (idxMatch != null) {
            index = idxMatch.groupValues[1].toInt()
            trimmed.substring(0, idxMatch.range.first)
        } else trimmed

        selector = when {
            body.startsWith("class.") -> ".${body.removePrefix("class.")}"
            body.startsWith("id.") -> "#${body.removePrefix("id.")}"
            body.startsWith("tag.") -> body.removePrefix("tag.")
            body == "text" -> "*"
            else -> body
        }
        return selector to index
    }

    private fun selectFirst(root: Element, rule: String): Element? {
        val cleanRule = if (rule.contains('@')) rule.substring(0, rule.lastIndexOf('@')) else rule
        val segments = cleanRule.split("@")
        var current: Element = root
        for (seg in segments) {
            if (seg.isBlank()) continue
            val (selector, index) = parseSelector(seg)
            var selected = current.select(selector)
            if (index != null) {
                selected = Elements(applyIndex(selected, index))
            }
            current = selected.firstOrNull() ?: return null
        }
        return current
    }

    private fun applyIndex(list: List<Element>, index: Int): Element? {
        return when {
            list.isEmpty() -> null
            index >= 0 && index < list.size -> list[index]
            index < 0 && -index <= list.size -> list[list.size + index]
            else -> null
        }
    }

    private fun extractAttr(el: Element, attr: String): String {
        return when (attr) {
            "text" -> el.text()
            "ownText" -> el.ownText()
            "html" -> el.html()
            "" -> el.text()
            else -> el.attr(attr)
        }
    }

    private val DIRECT_VALUE_RULES = setOf(
        "text",
        "ownText",
        "html",
        "value",
        "href",
        "src",
        "data-original",
    )
}
