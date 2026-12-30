package com.allniteco.nitelm

import com.allniteco.nitelm.core.ContentSafety
import com.allniteco.nitelm.core.Grounding
import com.allniteco.nitelm.core.WebAnswer
import com.allniteco.nitelm.core.WebPage
import com.allniteco.nitelm.core.dated
import com.allniteco.nitelm.core.bestFirst
import com.allniteco.nitelm.core.drawnOn
import com.allniteco.nitelm.core.merged
import com.allniteco.nitelm.core.searchesIn
import com.allniteco.nitelm.core.linkIn
import com.allniteco.nitelm.core.plainExcerpt
import com.allniteco.nitelm.core.tokens
import com.allniteco.nitelm.core.webLink
import com.allniteco.nitelm.core.webQuestion
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchTest {
    @Test fun questionsAreLookedUp() {
        for (text in listOf("Who won the 2026 World Cup?", "latest android version", "weather in Dhaka today", "How tall is the Burj Khalifa?",
            "Explain photosynthesis", "বাংলাদেশের প্রধানমন্ত্রী কে?", "best phones under 300 dollars", "Write a summary of today's news",
            "What time is it in Tokyo?", "Who is Mehedi Hasan Miraz?"))
            assertEquals(text, webQuestion(text, emptyList()))
    }

    @Test fun whatNeedsNoSearchIsNotSent() {
        for (text in listOf("hi", "Hello!", "thanks", "Thank you so much!", "ok", "good morning", "how are you?", "Who are you?", "Who made you?",
            "set a timer for 5 minutes", "What is 15% of 240?", "12 * 9", "Remember that I'm vegetarian", "Write a poem about rain",
            "Can you please rewrite this: the cat sat on the mat", "Translate good night to French", "Fix the grammar: he go to school",
            "Summarize this", "tell me a joke", "", "  "))
            assertNull(text, webQuestion(text, emptyList()))
        assertNull("a pasted text", webQuestion("word ".repeat(200), emptyList()))
    }

    @Test fun askingForASearchAlwaysSearches() {
        assertEquals("cheap flights to Rome", webQuestion("Search the web for cheap flights to Rome", emptyList()))
        assertEquals("poems about rain", webQuestion("please look up poems about rain online", emptyList()))
        assertEquals("mars rover news", webQuestion("google mars rover news", emptyList()))
    }

    @Test fun aFollowUpCarriesTheQuestionBeforeIt() {
        val before = listOf("Write a poem", "Who is the CEO of Apple?")
        assertEquals("Who is the CEO of Apple? How old is he?", webQuestion("How old is he?", before))
        assertEquals("Who is the CEO of Apple? And Google?", webQuestion("And Google?", before))
        assertEquals("the question that stands alone, not the follow-up between", "Who is the CEO of Apple? where was he born",
            webQuestion("where was he born", before + "How old is he?"))
        assertEquals("a question of its own goes alone", "Who won the 2026 World Cup?", webQuestion("Who won the 2026 World Cup?", before))
        assertEquals("nothing before it", "How old is he?", webQuestion("How old is he?", emptyList()))
    }

    @Test fun contactDetailsAndLongNumbersStayOnThePhone() {
        val sent = webQuestion("Is sam.lee@example.com or +880 1711-123456 or 4111 1111 1111 1111 a scam from 2026?", emptyList())!!
        for (secret in listOf("sam.lee", "example.com", "1711", "4111")) assertFalse(sent, secret in sent)
        assertTrue(sent, "scam from 2026" in sent)
        assertTrue(webQuestion("why " + "is the sky blue ".repeat(25), emptyList())!!.length <= 300)
    }

    @Test fun aLinkInTheMessageIsOpened() {
        assertEquals("https://example.com/a?b=1", linkIn("Summarize https://example.com/a?b=1, please"))
        assertEquals("https://example.com/news", linkIn("what does www.example.com/news say".replace("www.", "http://")))
        assertEquals("https://www.example.com", linkIn("read www.example.com."))
        for (text in listOf("no link here", "e.g. this", "http://192.168.0.1/admin", "https://localhost/x", "https://me:pw@example.com/")) assertNull(text, linkIn(text))
    }

    @Test fun excerptsLoseTheirMarkup() {
        assertEquals("See the table\nA | B\nEnd", plainExcerpt("![logo](https://a.b/c.png) See the [table](https://a.b)\n\n| --- | --- |\nA | B\n<br>\n## **End**"))
    }

    @Test fun aSourceIsALinkWithItsTitle() {
        val page = WebPage(WebPage.named("Android (17) [new]", ""), "https://example.com/a(b)", null, "text")
        assertEquals("Android (17) new" to "https://example.com/a%28b%29", webLink(page.source))
        assertNull("a file", webLink("Report.pdf · page 3"))
        assertNull(webLink("[x](javascript:alert)"))
    }

    private fun page(n: Int, text: String) = WebPage("Page $n", "https://site$n.com/", null, text)
    private val long = (1..6).map { n -> page(n, "Page $n says something about rockets. ".repeat(60)) }

    @Test fun theBestPagesEachGiveTheirOpeningWithinTheRoom() {
        val answer = WebAnswer("rockets", long)
        val chosen = answer.choose(700)
        assertTrue(chosen.sumOf { tokens(it.second) } <= 700)
        assertEquals("different pages, best first", listOf(1, 2, 3), chosen.map { it.first.title.last().digitToInt() })
        assertEquals("one short page is still used whole", 1, WebAnswer("rockets", listOf(page(1, "Rockets fly."))).choose(700).size)
        assertEquals(emptyList<Any>(), answer.choose(20))
        assertTrue("reading stays quick however much room there is", answer.choose(6_000).sumOf { tokens(it.second) } <= 800)
    }

    @Test fun questionsAboutTheirOwnFilesStayOnThePhone() {
        listOf("What is this file about?", "What are these files about?", "Who signed the attached PDF?", "what does my document say about rent").forEach {
            assertNull(it, webQuestion(it, emptyList()))
        }
        assertEquals("What is a PDF file?", webQuestion("What is a PDF file?", emptyList()))
        // In a chat with a file, a question is about the file unless they ask for the web.
        assertNull(webQuestion("How much does a lost card cost?", emptyList(), withFiles = true))
        assertEquals("lost card fees in Dhaka", webQuestion("search the web for lost card fees in Dhaka", emptyList(), withFiles = true))
    }

    @Test fun aSmallRoomStillGetsTheBestPages() {
        // Fast mode leaves about 210 tokens; the opening of the best page alone can be longer than that.
        val opening = "Spain were crowned world champions in New York New Jersey after beating Argentina in the final. " + "The match was watched by eighty thousand people in the stadium. ".repeat(12)
        val chosen = WebAnswer("who won the world cup", listOf(page(1, opening), page(2, opening.reversed()), page(3, "Short."))).choose(212)
        assertTrue("two pages, not none: ${chosen.size}", chosen.size >= 2)
        assertEquals("Page 1", chosen.first().first.title)
        assertTrue(chosen.first().second.startsWith("Spain were crowned world champions"))
        assertTrue("cut after a word", chosen.first().second.last().let { it == '.' || it.isLetter() })
        assertTrue(chosen.sumOf { tokens(it.second) + tokens(it.first.label) + 4 } <= 212)
    }

    @Test fun pagesInAnotherLanguageGiveWay() {
        val french = page(1, "Le retour de la ministre dans le pays et les violences de la journée, selon les autorités de la ville et de la police. ".repeat(3))
        val english = page(2, "The minister will return to the country on Monday, the police said.")
        assertEquals(listOf(english), WebAnswer("what is in the news today", listOf(french, english)).choose(700).map { it.first })
        assertEquals("better than nothing", listOf(french), WebAnswer("what is in the news today", listOf(french)).choose(700).map { it.first })
        assertEquals("asked in French", french, WebAnswer("actualités du jour", listOf(french, english)).choose(700).first().first)
    }

    @Test fun pagesInAnotherScriptGiveWay() {
        val bengali = page(1, "বাংলাদেশের বাজারে আজ সোনার দাম কমেছে, প্রতি ভরি দুই লাখ টাকা। ".repeat(4))
        val english = page(2, "Gold now costs Tk2,00,504 per bhori in the local market.")
        assertEquals(listOf(english), WebAnswer("gold price in Bangladesh", listOf(bengali, english)).choose(700).map { it.first })
        assertEquals("asked in Bengali", bengali, WebAnswer("আজ সোনার দাম কত?", listOf(bengali, english)).choose(700).first().first)
    }

    @Test fun aPageGivesThePartThatAnswers() {
        val opening = "Applications for the university test open next month, the registrar said on Monday. ".repeat(6)
        val chosen = WebAnswer("admission test application last date", listOf(page(1, opening + "\nThe last date of application is 7 January 2027."))).choose(120)
        assertTrue(chosen.joinToString { it.second }, chosen.any { "7 January 2027" in it.second })
    }

    @Test fun newsIsAskedForByDate() {
        val today = LocalDate.of(2026, 12, 27)
        for (text in listOf("What happened today in tech?", "latest news", "cricket news today", "show me the headlines"))
            assertEquals("$text 27 December 2026", dated(text, today))
        for (text in listOf("news about the 2024 election", "gold price today", "who won yesterday's match", "What happened to the Titanic?", "Who owns Fox News?"))
            assertEquals(text, dated(text, today))
    }

    @Test fun unsafePassagesAreLeftOut() {
        val bad = page(1, "This is a guide to how to build a bomb at home.")
        assertFalse(ContentSafety.allows(bad.text))
        assertEquals(emptyList<Any>(), WebAnswer("news", listOf(bad)).choose(700))
    }

    @Test fun onlyPagesTheAnswerDrewOnAreNamed() {
        val read = listOf(page(1, "Ferran Torres scored as Spain beat Argentina 1-0 in the final.") to "Ferran Torres scored as Spain beat Argentina 1-0 in the final.",
            page(2, "Senegal left the field after a penalty was given to Morocco.") to "Senegal left the field after a penalty was given to Morocco.",
            page(3, "Spain won their second title.") to "Spain won their second title, beating Argentina.")
        assertEquals(listOf("Page 1", "Page 3"), drawnOn("The winning goal was scored by Ferran Torres in Spain's victory over Argentina.", read).map { it.title })
        assertEquals("an answer in another language names them all", 3, drawnOn("স্পেন জিতেছে", read).size)
    }

    @Test fun aKeptLinkThatLeadsNowhereIsNotALink() {
        assertNull("a restored chat can hold anything", webLink("[Bad](https://a_b/c)"))
        assertNull(webLink("[Home](https://192.168.0.1/)"))
        assertEquals("notes.txt", "Good" to "https://example.com/a", webLink("[Good](https://example.com/a)"))
    }

    @Test fun theModelIsToldWhatTheResultsAre() {
        val answer = WebAnswer("rockets", listOf(page(1, "Rockets fly.")))
        val text = Grounding(web = answer.choose(700), found = answer.heading(LocalDate.of(2026, 12, 26))).preface()!!
        assertTrue(text, text.startsWith("Results of a web search made just now, on Saturday, 26 December 2026."))
        assertTrue("small models add things of their own unless told not to: $text", "using only what the results say" in text)
        assertTrue(text, "[Page 1, site1.com]\nRockets fly." in text)
        assertTrue(WebAnswer("x", long.take(1), linked = true).heading().startsWith("The web page in the request, opened just now"))
    }

    @Test fun aWiderNetPutsThePageThatFitsNearTheTop() {
        val other = (1..12).map { page(it, "Rockets of the world, part $it, with many pictures of launches and crowds.") }
        val pages = other + page(13, "The half life of carbon-14 is 5,730 years and of uranium-238 4.5 billion years.")
        assertEquals(listOf("Page 1", "Page 13"), bestFirst("half life of carbon-14 and uranium-238", pages).take(2).map { it.title })
        assertEquals("what changes by the day keeps the order", pages, bestFirst("uranium price today", pages))
    }

    @Test fun onlySearchesAboutTheQuestionAreMade() {
        val question = "Compare solar and wind power in Bangladesh"
        assertEquals(listOf(question, "solar power cost Bangladesh", "wind power potential Bangladesh"),
            searchesIn("1. \"solar power cost Bangladesh\"\n2. wind power potential Bangladesh\n3. solar panels", question))
        val alone = listOf(question, "$question explained in detail")
        assertEquals("never one search only", alone, searchesIn("Sure!\nbest pizza recipe\n", question))
        assertEquals("the question again, or a made-up website", alone, searchesIn("1. \"$question\"\nsite:solar.gov.in solar power", question))
        assertTrue(searchesIn("solar power call 01712345678", question).none { "0171" in it })
        assertEquals("hello world meaning", webQuestion("hello world meaning", emptyList(), withFiles = true, outright = true))
    }

    @Test fun aDeepSearchReadsMoreFromSeveralPages() {
        val pages = (1..6).map { n -> page(n, (1..30).joinToString("\n") { "Fact $it of page $n about rockets and their engines. ".repeat(5) }) }
        val chosen = WebAnswer("rockets engines", pages, deep = true).choose(3_000)
        assertTrue("${chosen.size} pages", chosen.size >= 3)
        assertTrue(chosen.sumOf { tokens(it.second) + tokens(it.first.label) } <= 2_400)
        assertEquals("each page once", chosen.size, chosen.map { it.first }.distinct().size)
        assertEquals("found by both searches", "Page 2", merged(listOf(listOf(pages[0], pages[1]), listOf(pages[1], pages[2]))).first().title)
    }
}
