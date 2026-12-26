package com.allniteco.nitelm

import android.os.SystemClock
import android.util.Log
import com.allniteco.nitelm.core.WebPage
import com.allniteco.nitelm.core.openLink
import com.allniteco.nitelm.core.readWeb
import com.allniteco.nitelm.core.readableHtml
import com.allniteco.nitelm.core.searchWeb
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

    @Test fun resultsAreRead() {
        val pages = WebPage.parse("""{"results":[
            {"title":"Android [version] history","url":"https://www.wikipedia.org/wiki/A(b)","published_at":"2026-12-24T00:32:13Z","snippet":"# Android\n**Android 17** is the [current](https://x.y/z) version."},
            {"title":"No text","url":"https://example.com","snippet":""},
            {"title":"Not a web address","url":"javascript:alert(1)","snippet":"Something long enough to be read by anyone."},
            {"title":"","url":"http://plain.example.com/x","published_at":null,"snippet":"A page without a title or a date, but with words."}]}""")
        assertEquals(2, pages.size)
        assertEquals("Android version history, wikipedia.org, 24 December 2026", pages[0].label)
        assertEquals("Android\nAndroid 17 is the current version.", pages[0].text)
        assertEquals("plain.example.com", pages[1].title)
        assertEquals("the same page is opened over https", "https://plain.example.com/x", pages[1].url)
        assertEquals(emptyList<WebPage>(), WebPage.parse("{}"))
    }

    @Test fun aRealSearchAnswersWithPages() {
        val answer = timed("search", 15_000) { searchWeb("Who won the 2026 FIFA World Cup?") }
        assertTrue(answer.pages.toString(), answer.pages.size >= 2 && answer.choose(700).any { "Spain" in it.second })
        val linked = timed("link", 40_000) { openLink("https://en.wikipedia.org/wiki/Bangladesh", "What is the capital? https://en.wikipedia.org/wiki/Bangladesh") }
        assertTrue(linked.linked && linked.choose(700).any { "Dhaka" in it.second })
    }
}
