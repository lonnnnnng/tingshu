package com.tingshu.app.core.rule

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

/** @author long */
class RuleParserTest {

    @Test
    fun `分页列表保留末级 tag 选择器`() {
        val document = Jsoup.parse(
            """
            <select class="jump-list">
              <option value="/book/p1.html">第1-30集</option>
              <option value="/book/p2.html">第31-60集</option>
            </select>
            """.trimIndent(),
        )

        val options = RuleParser.selectElements(document, "class.jump-list.0@tag.option")

        assertEquals(2, options.size)
        assertEquals("/book/p2.html", RuleParser.parseString(options[1], "value"))
    }

    @Test
    fun `当前元素可直接提取 href 属性`() {
        val element = Jsoup.parse("<a href='/episode/1'>第一集</a>").selectFirst("a")

        assertEquals("/episode/1", RuleParser.parseString(element, "href"))
        assertEquals("第一集", RuleParser.parseString(element, "text"))
    }
}
