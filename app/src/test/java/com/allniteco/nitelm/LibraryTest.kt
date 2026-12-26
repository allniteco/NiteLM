package com.allniteco.nitelm

import com.allniteco.nitelm.core.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip -> files.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.encodeToByteArray()) } }
    }.toByteArray()

    private val manual = passages("Manual.pdf", listOf(
        "The kettle holds two litres of water. Never fill it above the line.",
        "Cleaning. Descale the kettle every month with white vinegar, then rinse it twice.",
        "Warranty. The warranty lasts three years from the date of purchase.").joinToString("\u000C"))

    /** "Where is it?" shares no word with the sentence that says so, which in an article is the first one. */
    @Test fun theOpeningOfAFileIsAlwaysGiven() {
        val article = passages("Wikipedia: Sundarbans", "The Sundarbans is a mangrove forest in India and Bangladesh.\n\n" + (1..400).joinToString(" ") { "Animals such as deer live among the $it trees." })
        val chosen = relevant("In which countries is it and what animals live there?", article, article.toSet(), 700)
        assertEquals(article.first(), chosen.first())
        assertTrue(chosen.size > 1 && chosen.distinct().size == chosen.size)
        assertTrue(chosen.sumOf { tokens(it.text) + 12 } <= 700)
        // A project's file that was not added to this chat is only searched.
        assertTrue(relevant("Who won the football?", article, emptySet(), 700).isEmpty())
        assertEquals(article.first(), relevant("Summarize this", article, article.toSet(), 700).first())
    }

    @Test fun findsThePassageThatAnswersAndItsPage() {
        val hit = search("How long is the warranty?", manual, 200).first()
        assertEquals(3, hit.page)
        assertEquals("Manual.pdf · page 3", hit.source)
        assertEquals(2, search("how do I clean and descale it", manual, 200).first().page)
        assertTrue(search("Who won the football?", manual, 200).isEmpty())
    }

    @Test fun passagesStayWithinTheTokenBudget() {
        val book = passages("Book.txt", "The river runs past the mill and the river turns. ".repeat(2000))
        assertTrue(book.all { it.text.length <= 900 })
        assertTrue(search("river", book, 500).sumOf { tokens(it.text) } <= 500)
        assertTrue(search("নদী", passages("b.txt", "নদী বয়ে যায় মিলের পাশ দিয়ে। ".repeat(300)), 500).sumOf { tokens(it.text) } <= 500)
        assertEquals("nothing is lost", 2000 * 10, book.sumOf { it.text.split(' ').count(String::isNotEmpty) })
    }

    @Test fun readsWordSlidesSheetsAndText() {
        val word = zip("word/document.xml" to "<w:document xmlns:w='w'><w:p><w:r><w:t>Hello </w:t></w:r><w:r><w:t>there</w:t></w:r></w:p><w:p><w:r><w:t>Tom &amp; Ann</w:t></w:r></w:p></w:document>")
        assertEquals("Hello there\nTom & Ann", officeText(ByteArrayInputStream(word)))
        val slides = zip("ppt/slides/slide10.xml" to "<a xmlns:a='a'><a:p><a:t>Ten</a:t></a:p></a>", "ppt/slides/slide2.xml" to "<a xmlns:a='a'><a:p><a:t>Two</a:t></a:p></a>")
        assertEquals("Two\u000CTen", officeText(ByteArrayInputStream(slides)))
        val sheet = zip("xl/worksheets/sheet1.xml" to "<worksheet><row><c t='s'><v>1</v></c><c><v>42</v></c></row></worksheet>",
            "xl/sharedStrings.xml" to "<sst><si><t>No</t></si><si><t>Total</t></si></sst>")
        assertEquals("Total | 42", officeText(ByteArrayInputStream(sheet)))
        assertEquals("héllo", plainText("héllo".encodeToByteArray()))
        assertThrows(IOException::class.java) { plainText(byteArrayOf(0, 1, 2, 3)) }
        assertThrows(IOException::class.java) { officeText(ByteArrayInputStream(zip("other.bin" to "x"))) }
    }

    @Test fun aDocumentCannotPullInOtherFilesOrExplode() {
        val outside = zip("word/document.xml" to "<!DOCTYPE d [<!ENTITY x SYSTEM 'file:///etc/hosts'>]><w:document xmlns:w='w'><w:p><w:t>a&x;b</w:t></w:p></w:document>")
        val text = try { officeText(ByteArrayInputStream(outside)) } catch (_: IOException) { "" }
        assertFalse("localhost" in text)
        val bomb = zip("word/document.xml" to "<w:document xmlns:w='w'><w:p><w:t>" + "a".repeat(70_000_000) + "</w:t></w:p></w:document>")
        assertThrows(IOException::class.java) { officeText(ByteArrayInputStream(bomb)) }
    }

    @Test fun theCalculatorAnswersSumsAndLeavesEverythingElse() {
        fun sum(prompt: String) = toolNotes(prompt, LocalDateTime.of(2026, 12, 26, 14, 5)).joinToString()
        assertTrue("23*47 = 1081" in sum("What is 23*47?"))
        assertTrue("= 14" in sum("calculate 2 + 3 * 4"))
        assertTrue("= 36" in sum("What's 15% of 240?"))
        assertTrue("= 1500000" in sum("how much is 1,000,000 * 1.5"))
        assertTrue("= 512" in sum("what is 2^3^2"))
        assertTrue("= 0.3" in sum("what is 0.1 + 0.2"))
        listOf("What is 24/7 support?", "What is COVID-19?", "Is 2020-2024 a term?", "what is 5 / 0", "What is a cat?", "what is " + "(".repeat(5000) + "1+1",
            "Tell me about 9*9 grids").forEach { assertEquals(it.take(30), "", sum(it)) }
        assertTrue("Saturday, 26 December 2026, 14:05" in sum("What day is it today?"))
    }

    @Test fun rememberRequestsAreMemoriesAndQuestionsAreNot() {
        assertEquals("I'm allergic to peanuts", memoryIn("Remember that I'm allergic to peanuts."))
        assertEquals("my dog is Rex", memoryIn("please remember my dog is Rex"))
        assertNull(memoryIn("Do you remember my name?"))
        assertNull(memoryIn("Remember when we talked about Rome?"))
        assertNull(memoryIn("remember"))
    }

    @Test fun thePrefaceCarriesOnlyWhatThereIs() {
        // A small model takes "my dog" for its own.
        assertEquals("the user's dog is Rex, the user is vegetarian and the user has two cats. Call the user Sam",
            aboutUser("my dog is Rex, I'm vegetarian and I have two cats. Call me Sam"))
        assertNull(Grounding().preface())
        val text = Grounding(memories = listOf("My name is Sam"), instructions = "Be brief", passages = manual.take(1)).preface()!!
        assertTrue("the user's name is Sam" in text && "Be brief" in text && "Manual.pdf · page 1" in text)
    }

    @Test fun filesFollowTheirChatOrProject() {
        val chat = Document("1", "a.txt", null, setOf("c1"), 1)
        val project = Document("2", "b.txt", "Work", emptySet(), 1)
        val data = LibraryData(documents = listOf(chat, project), memories = listOf(Memory("m", "x"), Memory("n", "y", "Work")))
        assertEquals(listOf(chat), data.documentsFor(Conversation(id = "c1")))
        assertEquals(listOf(project), data.documentsFor(Conversation(id = "c2", project = "Work")))
        assertEquals(2, data.memoriesFor("Work").size)
        assertEquals(1, data.memoriesFor("Personal").size)
        // The chat's own file goes with it; a project's stays.
        assertEquals(listOf(project), data.withoutChats { it != "c1" }.documents)
    }
}
