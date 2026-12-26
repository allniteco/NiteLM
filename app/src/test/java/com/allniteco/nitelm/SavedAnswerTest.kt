package com.allniteco.nitelm

import com.allniteco.nitelm.core.officeText
import com.allniteco.nitelm.core.readableHtml
import com.allniteco.nitelm.core.webAddress
import com.allniteco.nitelm.ui.answerTitle
import com.allniteco.nitelm.ui.plainAnswer
import com.allniteco.nitelm.ui.wordDocument
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class SavedAnswerTest {
    private val answer = "# Plan & budget\n\nStart **early** and use `a < b`.\n\n- First\n- Second\n\n| Day | Task |\n|---|---|\n| Mon | Read |\n\n```\nval x = 1\n```"

    /** NiteLM's own reader, which real Word files go through too, must find every word again. */
    @Test fun aWordFileHoldsTheWholeAnswer() {
        val file = wordDocument(answer)
        val text = officeText(ByteArrayInputStream(file))
        for (words in listOf("Plan & budget", "Start early and use a < b.", "First", "Second", "Mon", "Read", "val x = 1")) assertTrue("$words in $text", words in text)
        assertFalse(text, "**" in text || "|--" in text || "# " in text)
        val parts = ZipInputStream(ByteArrayInputStream(file)).use { zip -> generateSequence { zip.nextEntry?.name }.toList() }
        assertEquals("[Content_Types].xml", parts.first())
        assertTrue("_rels/.rels" in parts)
        val xml = ZipInputStream(ByteArrayInputStream(file)).use { zip -> generateSequence { zip.nextEntry }.first { it.name == "word/document.xml" }; zip.readBytes().decodeToString() }
        assertEquals("both bullets hang", 2, Regex("w:hanging").findAll(xml).count())
        assertTrue("early stays bold", Regex("<w:b/></w:rPr><w:t[^>]*>early<").containsMatchIn(xml))
    }

    @Test fun charactersXmlForbidsAreLeftOut() = assertTrue("ab" in officeText(ByteArrayInputStream(wordDocument("a\u0001b"))))

    @Test fun messagesCarryNoMarkup() =
        assertEquals("Plan & budget\n\nStart early and use a < b.\n\n• First\n• Second", plainAnswer(answer.substringBefore("\n\n| Day")))

    @Test fun aFileIsNamedAfterItsAnswer() {
        assertEquals("Plan & budget", answerTitle(answer))
        assertEquals("What a b c", answerTitle("What? a/b: **c**\nmore"))
        assertEquals("NiteLM answer", answerTitle("???"))
        assertEquals("cut between words", "I was not able to find direct information on the", answerTitle("I was not able to find direct information on the countries."))
        assertEquals(50, answerTitle("x".repeat(80)).length)
    }

    @Test fun onlyWebAddressesAreOpened() {
        assertEquals("https://example.com/a?b=1", webAddress(" https://example.com/a?b=1 "))
        assertEquals("https://example.com/a", webAddress("http://example.com/a"))
        assertEquals("https://example.com", webAddress("example.com"))
        for (text in listOf("photosynthesis", "file:///data/x", "javascript:alert(1)", "https://192.168.0.1/", "https://localhost/x", "https://user@evil.com/", "what is 3.5", "content://x"))
            assertNull(text, webAddress(text))
    }

    @Test fun aPageIsReducedToItsArticle() {
        val html = "<html><head><title>My &amp; page</title><style>x{}</style></head><body><nav>Home Shop</nav><article><h1>Hello</h1><p>Words.</p><script>bad()</script></article><footer>© us</footer></body></html>"
        val (title, body) = readableHtml(html)
        assertEquals("My &amp; page", title)
        assertTrue("Hello" in body && "Words." in body)
        for (junk in listOf("Shop", "bad()", "© us", "x{}")) assertFalse(junk, junk in body)
        assertTrue("Only this" in readableHtml("<p>Only this</p>").second)
    }
}
