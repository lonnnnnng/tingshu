package com.tingshu.app.core.source

import org.junit.Assert.assertEquals
import org.junit.Test

/** @author long */
class WebSourceServiceTest {

    @Test
    fun `resolves relative detail cover against source base url`() {
        assertEquals(
            "https://m.70ts.com/public/cover/book.jpg",
            WebSourceService().withPrefix(
                url = "/public/cover/book.jpg",
                prefix = "",
                base = "https://m.70ts.com",
            ),
        )
    }

}
