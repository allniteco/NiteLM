package com.allniteco.nitelm

import android.os.SystemClock
import android.util.Log
import com.allniteco.nitelm.core.readWeb
import com.allniteco.nitelm.core.readableHtml
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class WebPageDeviceTest {
    private fun <T> timed(name: String, limit: Long, work: () -> T): T {
        val start = SystemClock.elapsedRealtime()
        return work().also {
            val took = SystemClock.elapsedRealtime() - start
            Log.i("WebPage", "$name took $took ms")
            assertTrue("$name took $took ms", took < limit)
        }
    }

    /** Android's regular expressions can run out of stack or crawl on pages made (or broken) to trip them. */
    @Test fun hugeAndBrokenPagesAreCleanedInTime() {
        val article = "<article><p>The words that matter, long enough to count as an article.</p></article>"
        val pages = mapOf(
            "long script" to "<body><script>" + "a<b;".repeat(700_000) + "</script>$article</body>",
            "unclosed tags" to "<body>" + "<nav><form>".repeat(60_000) + article,
            "unclosed comments" to "<body>$article" + "<!-- ".repeat(300_000),
            "deep tags" to "<body>" + "<div>".repeat(300_000) + article)
        for ((name, html) in pages) assertTrue(name, "words that matter" in timed(name, 5_000) { readableHtml(html) }.second)
    }

    @Test fun readsARealPageAndARealArticle() {
        val (title, text) = timed("page", 40_000) { readWeb("https://en.wikipedia.org/wiki/Bangladesh") }
        assertTrue(title, "Bangladesh" in title)
        assertTrue("Dhaka" in text && "<" !in text.take(2_000))
        val (name, article) = timed("article", 40_000) { readWeb("photosynthesis") }
        assertEquals("Wikipedia: Photosynthesis", name)
        assertTrue("light" in article)
        assertTrue(runCatching { readWeb("zzqqxxyyvvww kkjjhhgg") }.exceptionOrNull() is IOException)
    }
}
