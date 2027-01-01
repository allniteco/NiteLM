package com.allniteco.nitelm

import com.allniteco.nitelm.core.FileRequest
import com.allniteco.nitelm.core.FileType
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.fileAnswer
import com.allniteco.nitelm.core.fileRequest
import com.allniteco.nitelm.core.officeText
import com.allniteco.nitelm.core.suits
import com.allniteco.nitelm.ui.commaSeparated
import com.allniteco.nitelm.ui.deck
import com.allniteco.nitelm.ui.madeName
import com.allniteco.nitelm.ui.makeFile
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class MadeFileTest {
    private fun type(prompt: String) = fileRequest(prompt)?.type

    @Test fun aFileAskedForIsMade() {
        for ((prompt, type) in listOf(
            "Make a PDF about healthy breakfasts" to FileType.pdf,
            "Can you create a 5-slide presentation on volcanoes?" to FileType.pptx,
            "create me a powerpoint about the water cycle" to FileType.pptx,
            "I need a Word document explaining photosynthesis" to FileType.docx,
            "Write a report on climate change as a PDF" to FileType.pdf,
            "Write an essay on climate change in Word" to FileType.docx,
            "Please generate an Excel spreadsheet of my monthly budget" to FileType.xlsx,
            "Make a study timetable as an excel sheet" to FileType.xlsx,
            "Give me a CSV of the planets and their moons" to FileType.csv,
            "Summarize this article as a docx" to FileType.docx,
            "Turn this pdf into a presentation" to FileType.pptx,
            "Turn these slides into a PDF" to FileType.pdf,
            "Presentation about climate change" to FileType.pptx,
            "Make a landing page for my bakery" to FileType.html,
            "Create a python file that prints the primes below 100" to FileType.py,
            "Create a document about our summer trip" to FileType.docx,
            "make slides on photosynthesis" to FileType.pptx,
            "Write a cover letter and save it as a pdf" to FileType.pdf,
            "Create the presentation for my biology class" to FileType.pptx,
        )) assertEquals(prompt, type, type(prompt))
        assertEquals(FileRequest(FileType.py, "Hello.py"), fileRequest("write Hello.py that says hi"))
        assertEquals(FileRequest(FileType.json, "data.json"), fileRequest("Create data.json with three users"))
    }

    @Test fun otherMessagesMakeNone() {
        for (prompt in listOf(
            "How do I make a PDF?", "What is a PDF", "Summarize this PDF", "What does the presentation say about costs?", "Explain this document",
            "Write a python script that creates a pdf", "Write an email about the presentation tomorrow", "Give it to me in one word",
            "Write a summary of the presentation", "Don't make a PDF, just tell me", "My presentation went badly", "What's the word for happy in French?",
            "Translate the document to French", "hello", "", "Make a plan for my week", "How can I convert a docx to pdf?", "Is Excel better than Google Sheets?",
            "Write a function to parse json", "I have a presentation tomorrow, calm me down", "Give me tips for my presentation", "Write a poem", "I want to learn excel", "I need help with my presentation skills",
        )) assertNull(prompt, fileRequest(prompt))
    }

    @Test fun theAnswerBeforeCanGoInAFile() {
        for (prompt in listOf("Save that as a PDF", "now make it a pdf", "as pdf please", "pdf version", "Export this as a PDF file", "Can you make a PDF of this?", "Convert it to PDF", "make a pdf")) assertEquals(prompt, FileRequest(FileType.pdf, again = true), fileRequest(prompt))
        assertEquals(FileRequest(FileType.docx, again = true), fileRequest("put it in word"))
        assertFalse(fileRequest("Make it a PDF with a section on costs")!!.again)
        assertTrue(FileType.pdf.suits("Just words."))
        assertTrue("slides named in bold", FileType.pptx.suits("# Food\n\n**Slide 1: Why**\n- a\n\n**Slide 2: How**\n- b"))
        assertFalse("prose is not slides", FileType.pptx.suits("Just words."))
        assertTrue(FileType.xlsx.suits("Here:\n\n| A | B |\n|---|---|\n| 1 | 2 |"))
        assertFalse(FileType.xlsx.suits("a | b"))
    }

    @Test fun aChangeGivesTheSameKindOfFile() {
        val made = Message(user = false, text = "# A", made = "pptx")
        for (prompt in listOf("Add a slide about costs", "make it shorter", "Now translate it to French")) fileRequest(prompt, made).let { assertEquals(prompt, FileType.pptx to true, it?.type to it?.edit) }
        assertNull(fileRequest("What is a volcano?", made))
        assertNull(fileRequest("make it shorter", made.copy(made = null)))
        assertEquals("another kind when asked", FileType.pdf, fileRequest("make it a pdf", made)?.type)
    }

    @Test fun itSaysThatItCanMakeFiles() {
        for (prompt in listOf("Can you make PDFs?", "can you create files", "Can you make powerpoint presentations?", "What files can you make?", "Can you make pdf, word and excel files?")) assertNotNull(prompt, fileAnswer(prompt))
        for (prompt in listOf("Can you make a presentation about cats?", "Can you help me?", "can you write a poem")) assertNull(prompt, fileAnswer(prompt))
    }

    private val lesson = """
        Sure! Here is your presentation:

        # Volcanoes & "fire"

        How they form

        ## Slide 1: What they are
        - An opening in the **crust**
        - Magma < 1,300 °C
          - Deeper point
        1. First
        2. Second

        ## Types

        | Type | Height (m) | Cost |
        |---|---|---|
        | Shield | 4,169 | ${'$'}1,200.50 |
        | Cone | 300 | 45% |

        ### Detail
        ${"A long sentence about lava that goes on. ".repeat(40)}

        ```python
        print("a < b")
        ```

        ## بركان
        - الحمم البركانية

        Let me know if you want changes!
    """.trimIndent()

    private fun parts(file: ByteArray) = ZipInputStream(ByteArrayInputStream(file)).use { zip -> generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() } }

    /** Every part is well-formed, declared, and every link leads somewhere: what Office checks before it opens a file. */
    private fun whole(file: ByteArray): Map<String, String> {
        val parts = parts(file)
        val parser = DocumentBuilderFactory.newInstance()
        val read = parts.mapValues { (_, bytes) -> parser.newDocumentBuilder().parse(ByteArrayInputStream(bytes)) }
        val types = read.getValue("[Content_Types].xml").getElementsByTagName("Override").let { l -> (0 until l.length).map { l.item(it).attributes.getNamedItem("PartName").nodeValue.drop(1) } }
        assertEquals(parts.keys.filterNot { it.endsWith(".rels") || it.startsWith("[") }.toSet(), types.toSet())
        for ((name, doc) in read.filterKeys { it.endsWith(".rels") }) {
            val from = File("/" + name.substringBeforeLast("_rels/"))
            val l = doc.getElementsByTagName("Relationship")
            for (i in 0 until l.length) {
                val to = File(from, l.item(i).attributes.getNamedItem("Target").nodeValue).normalize().path.replace('\\', '/').trimStart('/')
                assertTrue("$name leads to $to", to in parts)
            }
        }
        return parts.mapValues { it.value.decodeToString() }
    }

    @Test fun everyOfficeFileIsWhole() {
        for (type in listOf(FileType.docx, FileType.pptx, FileType.xlsx)) for (text in listOf(lesson, "Plain words.", "", "| only |\n|---|", "```\ncode\n```", "# Title", "a\u0001b & <c>")) {
            val file = makeFile(text, type)
            whole(file)
            File("build/made").apply { mkdirs() }.resolve("${text.hashCode()}.${type.name}").writeBytes(file)
        }
        for (type in listOf(FileType.docx, FileType.pptx, FileType.xlsx)) {
            val text = officeText(ByteArrayInputStream(makeFile(lesson, type)))
            for (words in listOf("Shield", "4169", "Deeper point", "الحمم")) assertTrue("$words in $type: $text", words in text || words == "4169" && "4,169" in text)
            assertFalse("the model's words to the person stay out", "Sure!" in text || "Let me know" in text || "**" in text)
        }
    }

    @Test fun slidesAreCutWhereTheyFit() {
        val deck = deck(lesson)
        assertEquals("Volcanoes & \"fire\"", deck.title)
        assertEquals("How they form", deck.subtitle)
        assertEquals(listOf("What they are", "Types", "بركان"), deck.slides.map { it.title }.filterNot { "continued" in it })
        assertTrue("the long part goes on", deck.slides.count { it.title == "Types (continued)" } >= 1)
        val said = deck.slides.joinToString(" ") { s -> s.blocks.joinToString(" ") { it.text } }
        assertEquals("nothing is lost", 40, Regex("A long sentence about lava that goes on").findAll(said).count())
        assertEquals("every slide, when all headings are alike", listOf("One", "Two"), deck("# One\n- a\n# Two\n- b").slides.map { it.title })
        assertEquals("Climate Change.docx", madeName("# Climate Change as a Word Document\n\nText", "docx"))
        assertEquals("Planet table.xlsx", madeName("| Planet | Moons |\n|---|---|\n| Mars | 2 |", "xlsx"))
        assertEquals("How to save a page as a PDF.docx", madeName("# How to save a page as a PDF\n\nText", "docx"))
        // As 0.8B models really write them.
        for (text in listOf("# Presentation: Food\n**Slide 1: Why**\n**Bullet Points:**\n- - a\n**Slide 2: How**\n* b", "# # Food\n## Slide 1:\n## Why\n- a\n## Slide 2: \"## Slide 2: How\"\n- b", "# Food\n\nSlide 1: Why\n- a\nSlide 2: How\n- b")) deck(text).let { d ->
            assertEquals(text, listOf("Food", "Why", "How"), listOf(d.title) + d.slides.map { it.title })
            assertEquals(text, listOf("•  a", "•  b"), d.slides.map { it.blocks.single().text })
        }
        assertFalse("a new slide would push one out", "six" in FileType.pptx.instructions("Add a slide about costs", edit = true))
        assertTrue("{n}" !in FileType.pptx.instructions("x") && "up to \"Slide 5: " in FileType.pptx.instructions("Create a 5-slide presentation"))
        assertEquals(listOf("Intro"), deck("**My talk**\n\n**Intro**\n\n- a").slides.map { it.title })
    }

    @Test fun numbersInASpreadsheetAreNumbers() {
        val table = "| Item | Cost | Share | Id | Sum | Odd |\n|---|---|---|---|---|---|\n| Rent | $1,200.50 | 45% | 007 | =SUM(B2:B3) | =HYPERLINK(\"x\") |\n| Food | -300 | 5.5% | 12 | =B2*C2 | 3 apples |"
        val sheet = whole(makeFile(table, FileType.xlsx)).getValue("xl/worksheets/sheet1.xml")
        for (cell in listOf("<v>1200.50</v>", "<v>0.45</v>", "<v>-300</v>", "<v>0.055</v>", "<f>SUM(B2:B3)</f>", "<f>B2*C2</f>", ">007</t>", ">3 apples</t>", ">=HYPERLINK(&quot;x&quot;)</t>")) assertTrue(cell, cell in sheet)
        assertEquals("Item,Cost,Share\r\nRent,\"$1,200.50\",45%\r\n", commaSeparated("| Item | Cost | Share |\n|---|---|---|\n| Rent | $1,200.50 | 45% |"))
    }

    @Test fun codeAndNames() {
        val answer = "Here is the file:\n\n```python\nprint(1)\nprint(2)\n```\n\nRun it with:\n\n```\npython main.py\n```"
        assertEquals("print(1)\nprint(2)\n", makeFile(answer, FileType.py).decodeToString())
        assertEquals("main.py", madeName(answer, "py"))
        assertEquals("Hello.py", madeName(answer, "Hello.py"))
        assertEquals("Volcanoes & fire.pptx", madeName(lesson, "pptx"))
        val page = makeFile("# A & B\n\n- one\n- two\n\n1. x", FileType.html).decodeToString()
        assertTrue(page, "<title>A &amp; B</title>" in page && "<ul><li>one</li>\n<li>two</li></ul>" in page && "<ol><li value=\"1\">x</li></ol>" in page)
        assertEquals("<!DOCTYPE html><p>hi", makeFile("```html\n<!DOCTYPE html><p>hi\n```", FileType.html).decodeToString())
    }
}
