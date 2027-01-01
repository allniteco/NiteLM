package com.allniteco.nitelm.core

/*
 * Files asked for in the chat ("make a presentation about volcanoes"). The model writes the words, NiteLM builds the
 * file from them on this phone (ui/MadeFiles.kt). Rules decide and not the model, as small ones say they cannot make files.
 */

// Plain words: told of "# " and "- " signs, a 0.8B model copied them into its titles; slides are numbered, or it stops after one or two.
private const val DOCUMENT = "Write the complete text in Markdown, ready to be saved. First a heading that names only its subject, then the text. Long texts have section headings, letters have none. Write nothing else."

/** A kind of file NiteLM makes, by its ending. [stem] is what a file is called when its words give no title: set for code and data. */
internal enum class FileType(val label: String, val mime: String, private val guide: String, val stem: String? = null) {
    pdf("PDF", "application/pdf", DOCUMENT),
    docx("Word document", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", DOCUMENT),
    pptx("Presentation", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "Write a slide presentation in Markdown. First a heading with the title of the presentation. Then {n} slides: a heading for each, \"Slide 1: …\", \"Slide 2: …\" up to \"Slide {n}: …\", with three to five bullet points that each say one fact in full. Write nothing else."),
    xlsx("Spreadsheet", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "First write a heading with its title, then one Markdown table with a header row and one row for each entry, each number in a cell of its own. Write nothing else."),
    csv("CSV file", "text/csv", "Write one Markdown table with a header row and one row for each entry, each number in a cell of its own. Write nothing else."),
    md("Markdown file", "text/markdown", DOCUMENT),
    txt("Text file", "text/plain", "Write nothing else."),
    html("Web page", "text/html", "Write one complete HTML file, with its CSS and JavaScript in it, in one code block. Write nothing else.", "page"),
    json("JSON file", "application/json", CODE, "data"), xml("XML file", "text/xml", CODE, "data"),
    yaml("YAML file", "application/yaml", CODE, "data"), sql("SQL file", "application/sql", CODE, "query"),
    svg("SVG picture", "image/svg+xml", CODE, "picture"), css("CSS file", "text/css", CODE, "style"),
    py("Python file", "text/x-python", CODE, "main"), js("JavaScript file", "text/javascript", CODE, "main"),
    ts("TypeScript file", "text/plain", CODE, "main"), kt("Kotlin file", "text/plain", CODE, "Main"),
    java("Java file", "text/x-java", CODE, "Main"), c("C file", "text/x-csrc", CODE, "main"),
    cpp("C++ file", "text/x-c++src", CODE, "main"), cs("C# file", "text/plain", CODE, "Program"),
    sh("Shell script", "application/x-sh", CODE, "script"), bat("Batch file", "text/plain", CODE, "script"),
    ics("Calendar file", "text/calendar", CODE, "event"), vcf("Contact file", "text/vcard", CODE, "contact"),
    srt("Subtitle file", "application/x-subrip", CODE, "subtitles"), tex("LaTeX file", "application/x-tex", CODE, "document");

    /** What the model is told beside [prompt], which may say how many slides it wants. [edit]: it changes the file made before. */
    fun instructions(prompt: String, edit: Boolean = false): String {
        // Told of a number of slides, a model drops one to make room for a new one.
        if (edit) return if (this == pptx) "Write the whole presentation again with this change, and keep every other slide as it is. It is in Markdown: a heading with the title, then a heading for each slide, \"Slide 1: …\", \"Slide 2: …\" and so on, with three to five bullet points. Write nothing else."
            else "Write all of it again with this change, and keep the rest as it is. ${instructions(prompt)}"
        val slides = Regex("""(?i)\b(\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|twelve)[ -](?:slides?|pages?)\b""").find(prompt)?.groupValues?.get(1) ?: "six"
        return if (this == pptx) guide.replace("{n}", slides) else if (guide == DOCUMENT) guide else "Your answer is saved as a $label. $guide"
    }
}
private const val CODE = "Write the complete contents in one code block. Write nothing else."

/** [type] and, when the person gave one, its [name]. [again]: the request adds nothing, so the answer before it is what goes in the file. [edit]: it changes the file made before. */
internal data class FileRequest(val type: FileType, val name: String? = null, val again: Boolean = false, val edit: Boolean = false) {
    /** Kept with the message: "pdf", or "notes.pdf". */
    val made get() = name ?: type.name
}

internal fun madeType(made: String) = FileType.entries.firstOrNull { it.name == made.substringAfterLast('.') } ?: FileType.txt

private val kinds: List<Pair<FileType, String>> = listOf(
    FileType.pdf to """pdf""",
    FileType.docx to """docx?|(?:ms |microsoft )?word (?:documents?|docs?|files?)|(?:ms|microsoft) word""",
    FileType.pptx to """pptx?|(?:microsoft )?power ?points?(?: presentation| slides?| deck)?|presentations?|slide ?(?:decks?|shows?)|pitch deck|slides""",
    FileType.xlsx to """xlsx?|(?:ms |microsoft )?excel(?: sheet| spreadsheet| workbook)?|spread ?sheets?|workbook""",
    FileType.csv to """csv""",
    FileType.html to """html?|web ?page|landing page|website""",
    FileType.txt to """txt|(?:plain )?text file""",
    FileType.md to """markdown(?= (?:file|document|format))|md(?= file)""",
    FileType.svg to """svg""", FileType.json to """json(?= file)""", FileType.xml to """xml(?= file)""", FileType.yaml to """ya?ml(?= file)""",
    FileType.sql to """sql(?= file)""", FileType.css to """css(?= file)""", FileType.py to """py(?:thon)?(?= file)""", FileType.js to """(?:js|javascript)(?= file)""",
    FileType.ts to """(?:ts|typescript)(?= file)""", FileType.kt to """(?:kt|kotlin)(?= file)""", FileType.java to """java(?= file)""", FileType.cpp to """(?:cpp|c\+\+)(?= file)""",
    FileType.cs to """(?:cs|c#)(?= file)""", FileType.c to """c(?= file)""", FileType.sh to """(?:sh|bash|shell)(?= (?:file|script))""", FileType.bat to """(?:bat|batch)(?= file)""",
    FileType.ics to """ics|calendar(?= file)""", FileType.vcf to """vcf|vcard|contact(?= file)""", FileType.srt to """srt|subtitles?(?= file)""", FileType.tex to """(?:la)?tex(?= (?:file|document))""",
)
private val kind = kinds.joinToString("|") { it.second }
/** "document" says no kind, so it counts only where it is plainly what to make. */
private const val PLAIN = """documents?"""
private const val MAKE = """(?:make|create|generate|write|build|prepare|produce|design|draft|compile|export|save|convert|turn|change|transform|put|give|get|send|need|want|download)"""
/** Words that end "make a short ten-page …": after them comes what it is about, or what it is made from. */
private const val LINK = """(?:to|for|about|of|in|on|with|from|at|by|that|which|who|and|or|as|into|this|these|those|my|our|your|his|her|their|using|script|code|function|program|app|macro|email|how|not|is|are)"""
private const val END = """(?![\w-])(?! (?:reader|viewer|editor|converter|parser|library|skills?|tips|tag|element))"""
private const val NAMED = """([\w-]{1,60}\.(?:pdf|docx|pptx|xlsx|csv|md|txt|html|json|xml|yaml|sql|svg|css|py|js|ts|kt|java|cpp|cs|c|sh|bat|ics|vcf|srt|tex))"""

private val direct = Regex("""\b$MAKE(?: me| us)?(?: (?:an?|the|some|one|another))?(?: (?!$LINK\b)[\w'-]+,?){0,5}? \.?($kind|$PLAIN)$END""")
private val target = Regex("""\b(?:as|into|to|in)(?: an?(?: (?!$LINK\b)[\w'-]+){0,2}?)? \.?($kind|word(?! of\b))$END""")
private val topic = Regex("""^(?:an? |the )?(?:(?!$LINK\b)[\w'-]+ ){0,3}?($kind) (?:about|on|explaining|covering|comparing|introducing) \S""")
private val only = Regex("""^(?:an? |the )?\.?($kind|word)(?: (?:file|version|format|form|document|copy|one))?$""")
private val named = Regex("""\b$MAKE\b.*?(?<![\w./-])$NAMED(?!\w)""")
private val polite = Regex("""^(?:(?:now|ok|okay|hey|hi|nitelm|please|and|also|then|so|great|thanks|can you|could you|would you|will you|can i (?:have|get)|could i (?:have|get)|i want you to|i need you to|i(?:'d| would) like(?: you to)?|help me(?: to)?|let'?s|just)[, ]+)+""")
private val question = Regex("""^(?:how|what|why|which|who|where|when|is|are|was|were|does|do|did|has|should|explain how|tell me (?:how|what|why|about)|teach me)\b""")
private val makes = Regex("""^(?:make|create|generate|write|build|prepare|produce|design|draft|compile)\b""")
private val turns = Regex("""\b(?:export|save|convert|turn|change|transform|put|make|give|get|send|download|format|write|create|generate|prepare|summari[sz]e|list|explain|describe|translate|have|want|need)\b""")
private val refused = Regex("""\b(?:don'?t|do not|never|no need to|without)(?: \w+){0,3} (?:an? |the )?(?:$kind)\b""")
private val able = Regex("""^(?:hey |hi |nitelm,? )*(?:(?:can|could|do|will) (?:you|nitelm)|are you able to)(?: also| really)? (?:make|create|generate|produce|export|save|write|build)(?: (?:me|a|an|any|some|other|different))* (?:(?:$kind|word|excel|powerpoint|office)(?:,? (?:and |or )?)?)*(?:files?|documents?|pdfs?|presentations?|spreadsheets?|slides)?$|^(?:what|which)(?: kinds? of| types? of| sorts? of)? files? (?:formats? )?can you (?:make|create|generate|export)$""")
/** Words that say nothing about what is to be in the file. */
private val filler = Regex("""\b(?:$MAKE|have|do|me|us|it|this|that|these|those|the|above|your|last|previous|answer|response|reply|text|chat|everything|all|of|from|as|to|into|in|an?|for|i|you|now|also|too|please|file|format|form|version|copy|document|word|one|same|thing|nice|good|proper|new|downloadable|can|could|would|like|so|instead|and|out|up|again|with|using)\b|[^\p{L}\p{N}]""")

/** The file [prompt] asks for; null when it asks for none. English only, as the other rules. */
internal fun fileRequest(prompt: String): FileRequest? {
    // A long message is mostly something pasted: what is wanted stands at its start or its end.
    val lines = prompt.trim().lines().filter { it.isNotBlank() }.ifEmpty { return null }
    val ends = if (lines.size == 1) listOf(lines[0].take(600)) else listOf(lines.first().take(400), lines.last().takeLast(400))
    return ends.firstNotNullOfOrNull { read(it, whole = lines.size == 1) }
}

private fun read(line: String, whole: Boolean): FileRequest? {
    val text = line.trim().lowercase().replace('’', '\'').replace(Regex("\\s+"), " ").trimEnd('.', '!', '?', ' ').removeSuffix(" please").trimEnd(',', ' ').replace(polite, "")
    if (question.containsMatchIn(text) || refused.containsMatchIn(text)) return null
    named.find(text)?.groupValues?.get(1)?.let { name -> return FileRequest(madeType(name), Regex("(?i)" + Regex.escape(name)).find(line)?.value ?: name) }
    val said = only.find(text)?.groupValues?.get(1)
        // What it is turned into counts before what it is made from: "turn these slides into a PDF".
        ?: target.findAll(text).lastOrNull { turns.containsMatchIn(text.substring(0, it.range.first)) || text.startsWith(it.value) }?.groupValues?.get(1)
        ?: direct.find(text)?.takeIf { it.groupValues[1].let { said -> !Regex(PLAIN).matches(said) || makes.containsMatchIn(text) } }?.groupValues?.get(1)
        ?: topic.find(text)?.groupValues?.get(1) ?: return null
    val type = kinds.firstOrNull { Regex(it.second.replace(Regex("""\(\?= (?:[^()]|\([^()]*\))*\)"""), "")).matches(said) }?.first ?: FileType.docx
    val rest = text.replace(Regex("""\b(?:$kind)\b"""), " ").replace(filler, "")
    return FileRequest(type, again = whole && rest.isEmpty())
}

private val edits = Regex("""^(?:add|remove|delete|drop|change|replace|make (?:it|this|that|them|the)|shorten|lengthen|expand|extend|rewrite|update|fix|translate|include|edit|correct|improve|simplify|use|try again|redo)\b""")

/** What [prompt] asks NiteLM to make, [last] being the answer before it: a change to a file it just made gives that kind of file again. */
internal fun fileRequest(prompt: String, last: Message?): FileRequest? = fileRequest(prompt)
    ?: last?.made?.takeIf { prompt.length < 400 && edits.containsMatchIn(prompt.trim().lowercase().replace(polite, "")) }?.let { FileRequest(madeType(it), it.takeIf { m -> '.' in m }, edit = true) }

/** Whether [text] as it stands makes a good file of this kind: slides need headings, a spreadsheet needs a table, code needs code. */
internal fun FileType.suits(text: String) = when {
    this == FileType.pptx -> Regex("""(?mi)^ {0,3}(?:#{1,6} |\**slide \d+\b)""").findAll(text).count() > 1
    this == FileType.xlsx || this == FileType.csv -> Regex("""(?m)^\s*\|.*\n\s*\|[ :|-]+$""").containsMatchIn(text)
    stem != null -> "```" in text
    else -> true
}

/** What the phone answers itself: whether it can make files. A small model would say that it cannot. */
internal fun fileAnswer(prompt: String): String? = ABLE.takeIf { prompt.length < 200 && able.matches(prompt.trim().lowercase().replace(Regex("\\s+"), " ").trimEnd('.', '!', '?', ' ')) }
internal const val ABLE = "Yes. I can make PDF, Word, PowerPoint, Excel, CSV, web page, Markdown, text and code files, all on this phone. Say what you need, for example “Make a presentation about volcanoes” or “Save that as a PDF”."
