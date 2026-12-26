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
        // Passages are cut shorter when room is short; the file's own first words still come first.
        assertTrue(article.first().text.startsWith(chosen.first().text))
        assertTrue("India and Bangladesh" in chosen.first().text)
        assertTrue(chosen.size > 1 && chosen.distinct().size == chosen.size)
        assertTrue(chosen.sumOf { tokens(it.text) + 12 } <= 700)
        // A project's file that was not added to this chat is only searched.
        assertTrue(relevant("Who won the football?", article, emptySet(), 700).isEmpty())
        assertTrue(article.first().text.startsWith(relevant("Summarize this", article, article.toSet(), 700).first().text))
    }

    /** Fast mode leaves a file about 210 to 350 tokens, and one passage can take 212. */
    @Test fun aSmallRoomStillGetsTheOpeningAndTheAnswerOfALongFile() {
        val filler = (1..30).joinToString(" ") { "Section $it talks about ordinary matters of the office and how the staff are to deal with them." }
        val file = passages("Contract.pdf", "This contract is between Rahim and the city library. " + filler + " The deposit is 5,000 taka and is paid back in June. " + filler)
        for (room in listOf(212, 350)) {
            val chosen = relevant("How much is the deposit?", file, file.toSet(), room)
            assertTrue("$room: the answer", chosen.any { "5,000 taka" in it.text })
            assertTrue("$room: the opening", chosen.first().text.startsWith("This contract is between Rahim"))
            assertTrue("$room: fits", chosen.sumOf { tokens(it.text) + 12 } <= room)
            assertTrue("$room: about nothing named", relevant("Summarize this", file, file.toSet(), room).first().text.startsWith("This contract"))
        }
    }

    @Test fun aFileWaitsUntilItIsSentAndThenBelongsToThatMessage() {
        val chat = Conversation(id = "a")
        val file = Document("1", "CV.pdf", null, setOf("a"), 900)
        val data = LibraryData(documents = listOf(file, Document("2", "Other.pdf", null, setOf("b"), 900), Document("3", "Plan.pdf", "Work", emptySet(), 900)))
        assertEquals(listOf(file), data.waitingFor(chat))
        val sent = chat.appendUser("", data.waitingFor(chat).map { SentFile(it.id, it.name) })
        assertEquals("the message is the file itself, with no invented words", "", sent.messages.last().text)
        assertEquals(listOf(SentFile("1", "CV.pdf")), sent.messages.last().files)
        assertEquals("the chat is named after it", "CV", sent.title)
        assertTrue("the box is empty again", data.waitingFor(sent).isEmpty())
        val later = file.copy(id = "4", name = "Letter.pdf")
        assertEquals("one added later waits alone", listOf(later), data.copy(documents = data.documents + later).waitingFor(sent))
        assertTrue("a project's file was not added here", data.waitingFor(Conversation(id = "c", project = "Work")).isEmpty())
        assertTrue(data.waitingFor(null).isEmpty())
    }

    @Test fun aFileSentWithoutWordsAsksForItsMainPoints() {
        val one = Message(user = true, text = "", files = listOf(SentFile("1", "CV.pdf")))
        assertTrue(one.asked.startsWith("What is this file about?"))
        assertTrue(one.copy(files = one.files + SentFile("2", "B.pdf")).asked.startsWith("What are these files about?"))
        assertEquals("Is it signed?", one.copy(text = "Is it signed?").asked)
        assertTrue(asksForWhole(one.asked))
        for (q in listOf("Summarize this file", "What is it about?", "Give me the main points", "Sum up this file in one short paragraph. Use only what it says."))
            assertTrue(q, asksForWhole(q))
        for (q in listOf("What does it say about refunds?", "How much is the deposit?", "Summarize the section on warranty")) assertFalse(q, asksForWhole(q))
        fileStarters.forEach { assertTrue(it.text, it.text.isNotBlank()) }
    }

    /** The first file sent on a phone was answered from its first page and a half: the targets and the budget were never read. */
    @Test fun theWholeFileIsSampledNotOnlyItsStart() {
        val text = (1..7).joinToString("$PAGE_BREAK") { p -> "Page $p opens with fact number $p. " + "It then goes on about ordinary matters of the office. ".repeat(if (p == 1) 1 else 30) }
        val file = passages("Case.pdf", text)
        val chosen = relevant("What is this file about?", file, file.toSet(), 900)
        for (p in 1..7) assertTrue("page $p", chosen.any { it.page == p && "fact number $p" in it.text })
        assertEquals((1..7).toList(), chosen.map { it.page })
        val used = chosen.sumOf { tokens(it.text) + 12 }
        assertTrue("fits: $used", used <= 900)
        assertTrue("the room a short page leaves goes to the others: $used", used > 700)
        // The same file added three times is read once.
        assertEquals(chosen, relevant("What is this file about?", file + file + file, file.toSet(), 900))
        // A long file is sampled from start to end, never in crumbs.
        val book = passages("Book.pdf", (1..200).joinToString("$PAGE_BREAK") { "Chapter $it begins here and tells of the river. ".repeat(20) })
        val sample = relevant("Summarize this", book, book.toSet(), 900)
        assertTrue(sample.sumOf { tokens(it.text) + 12 } <= 900)
        assertEquals(1, sample.first().page)
        assertTrue("reaches the end: ${sample.last().page}", sample.last().page!! > 150)
        assertTrue(sample.all { tokens(it.text) >= 40 })
        // Without pages it is sampled just the same.
        val letter = passages("Notes.txt", (1..60).joinToString("\n\n") { "Paragraph $it. " + "Something was decided here. ".repeat(12) })
        assertTrue(relevant("Summarize this", letter, letter.toSet(), 900).last().text.let { t -> Regex("Paragraph (\\d+)").find(t)!!.groupValues[1].toInt() > 40 })
    }

    /** Seen on an emulator: the page was found, but not the one sentence on it that answers. */
    @Test fun theSentenceThatAnswersIsGivenAmongManyThatSoundAlike() {
        val topics = listOf("opening hours", "borrowing books", "late returns", "the reading room", "the children's corner", "printing", "lost cards", "events", "guest visits", "quiet zones")
        val rules = "Rules of the Lakeside Community Library\n" + topics.mapIndexed { i, t ->
            "${i + 1}. About $t\n" + ("Members should ask the staff at the desk when something about $t is unclear. The team keeps notes about $t and reviews them every few months, " +
                "so that everyone is treated in the same way and visits stay pleasant. Suggestions about $t can be left in the box near the door.\n").repeat(3) +
                if (t == "lost cards") "Replacing a lost card costs 350 taka and takes four days.\n" else ""
        }.joinToString("").let { it.take(4200) + PAGE_BREAK + it.drop(4200) }
        val file = passages("library-rules.pdf", rules)
        for (room in listOf(212, 350, 450, 770)) for (q in listOf("How much is a lost card?", "How much does a lost card cost?")) {
            val chosen = relevant(q, file, file.toSet(), room)
            assertTrue("$room, $q: ${chosen.map { it.text.take(60) }}", chosen.any { "350 taka" in it.text })
        }
    }

    @Test fun decorationInAFileIsTidiedAndItsWordsAreKept() {
        val page = { n: Int, body: String -> "B E Y O N D  2 0 2 6 O F F I C I A L\n$n\n$body" }
        val text = listOf("S U B M I S S I O N\n24 DEC", page(2, "Orders placed 2,400,000\nA plan"), page(3, "Budget: Tk 6 crore"), page(4, "12\nThe end")).joinToString("$PAGE_BREAK")
        val pages = tidy(text).split(PAGE_BREAK)
        assertEquals("SUBMISSION\n24 DEC", pages[0])
        assertEquals("the running header and page number go", "Orders placed 2,400,000\nA plan", pages[1])
        assertEquals("Budget: Tk 6 crore", pages[2])
        assertEquals("a number that is not the page's stays", "12\nThe end", pages[3])
        val plain = "Shopping\n2\neggs\n\nI am a man. A B C"
        assertEquals("other files are left alone", plain, tidy(plain))
    }

    @Test fun filesSentBeforeMessagesKeptThemAreNotWaitingAgain() {
        val file = Document("1", "CV.pdf", null, setOf("a"), 900)
        val old = Conversation(id = "a").appendUser("What is this file about?")
        assertEquals(listOf(SentFile("1", "CV.pdf")), old.withEarlierFiles(listOf(file)).messages.first().files)
        assertEquals(old, old.withEarlierFiles(listOf(file.copy(chats = setOf("b")))))
        val empty = Conversation(id = "a")
        assertEquals("nothing was sent yet", empty, empty.withEarlierFiles(listOf(file)))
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
