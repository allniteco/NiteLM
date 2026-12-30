package com.allniteco.nitelm

import android.content.ContextWrapper
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.Document
import com.allniteco.nitelm.core.Library
import com.allniteco.nitelm.core.LibraryData
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Memory
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.SentFile
import com.allniteco.nitelm.core.Skill
import com.allniteco.nitelm.core.Snapshot
import com.allniteco.nitelm.core.appendMarkdownTo
import com.allniteco.nitelm.core.appendUser
import com.allniteco.nitelm.core.exportMarkdown
import com.allniteco.nitelm.core.readBackup
import com.allniteco.nitelm.core.writeBackup
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationStorageTest {
    @Test fun exportsFullHistoryAndReportsUnavailableDestination() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("phase05-export-", ".md", app.cacheDir)
        try {
            file.writeText("stale".repeat(30_000))
            val conversation = Conversation(messages = listOf(
                Message(user = true, text = "UTF-8: garden 🌱"),
                Message(user = false, text = "Line of a long reply.\n".repeat(3_000), incomplete = true),
            ))
            conversation.exportMarkdown(app.contentResolver, Uri.fromFile(file))
            val markdown = file.readText()
            assertEquals(buildString { conversation.appendMarkdownTo(this) }, markdown)
            assertTrue(markdown.length > 60_000)
            assertTrue(markdown.startsWith("## You\nUTF-8: garden 🌱"))
            assertTrue(markdown.endsWith("_Incomplete response_\n\n"))
            assertTrue(runCatching {
                conversation.exportMarkdown(app.contentResolver, Uri.fromFile(File(file, "invalid.md")))
            }.exceptionOrNull() is IOException)
        } finally {
            file.delete()
        }
    }

    @Test fun aBackupBringsEverythingToAnotherPhone() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "backup-").toFile()
        fun phone(name: String): Pair<ContextWrapper, Library> {
            val files = File(directory, name).apply { mkdirs() }
            val context = object : ContextWrapper(app) {
                override fun getFilesDir() = files
                override fun getCacheDir() = File(files, "cache").apply { mkdirs() }
            }
            return context to Library(context, this) { fail(it) }
        }
        try {
            val (old, library) = phone("old")
            val id = UUID.randomUUID().toString()
            File(old.filesDir, "library").mkdirs()
            File(old.filesDir, "library/$id").writeText("The boiler code is 4471. 🌱")
            library.load()
            val chat = Conversation(title = "Boiler", skill = "s", messages = listOf(Message(user = true, text = "What is the code?"), Message(user = false, text = "4471", sources = listOf("notes.txt"))))
            library.change { it.copy(memories = listOf(Memory("m", "I live in Dhaka")), documents = listOf(Document(id, "notes.txt", null, setOf(chat.id), 27)), instructions = mapOf("Home" to "Be brief"), skills = listOf(Skill("s", "Chef", "Answer as a chef.", listOf("What can I cook?")))) }
            val zip = File(directory, "backup.zip")
            val saved = Snapshot(listOf(chat))
            writeBackup(old, Uri.fromFile(zip), saved, library)

            val (new, empty) = phone("new")
            empty.load()
            assertEquals(saved.conversations, readBackup(new, Uri.fromFile(zip), empty).conversations)
            assertEquals(library.state.value, empty.state.value)
            assertEquals("The boiler code is 4471. 🌱", File(new.filesDir, "library/$id").readText())
            readBackup(new, Uri.fromFile(zip), empty)
            assertEquals("a second time adds nothing", library.state.value, empty.state.value)

            // Something else in a zip, a name that points outside, and a cut-off file change nothing.
            val (other, clean) = phone("other")
            clean.load()
            val bad = File(directory, "bad.zip")
            ZipOutputStream(bad.outputStream()).use { z ->
                listOf("library/../../evil", "../evil", "readme.txt").forEach { z.putNextEntry(ZipEntry(it)); z.write(1); z.closeEntry() }
            }
            val cut = File(directory, "cut.zip").apply { writeBytes(zip.readBytes().let { it.copyOf(it.size / 3) }) }
            listOf(bad, cut, File(directory, "text.zip").apply { writeText("hello") }).forEach {
                assertTrue(it.name, runCatching { readBackup(other, Uri.fromFile(it), clean) }.isFailure)
            }
            assertEquals(LibraryData(), clean.state.value)
            assertTrue(directory.walk().none { it.name == "evil" })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun aSentFileStaysWithItsMessageAndGoesWhenRemoved() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "files-").toFile()
        val context = object : ContextWrapper(app) { override fun getFilesDir() = directory }
        try {
            val store = LocalStore(context)
            val chat = Conversation(id = "c").appendUser("", listOf(SentFile("f", "Case \"1\" 🌱.pdf")))
            store.write(Snapshot(listOf(chat)))
            assertEquals(chat, store.read().conversations.single())
            assertTrue(store.read().keepsFiles)
            // A chat saved by the version before has no such note, so its files are given to its first message once.
            val before = org.json.JSONObject(store.encode(Snapshot(listOf(chat))).decodeToString()).apply { remove("keepsFiles") }
            assertFalse(store.decode(before.toString().encodeToByteArray()).keepsFiles)
            assertTrue(buildString { chat.appendMarkdownTo(this) }.startsWith("## You\n[File: Case"))

            val library = Library(context, this) { fail(it) }
            library.load()
            File(directory, "library").mkdirs()
            val files = listOf("f", "f.pdf").map { File(directory, "library/$it").apply { writeText("x") } }
            library.change { it.copy(documents = listOf(Document("f", "Case.pdf", null, setOf("c"), 1))) }
            assertEquals("x", library.text("f"))
            assertEquals(files[1], library.pdf("f"))
            library.remove("f")
            withTimeout(5_000) { while (files.any { it.exists() }) delay(20) }
            assertNull("the card says it is gone", library.text("f"))
            assertNull(library.pdf("f"))
        } finally { directory.deleteRecursively() }
    }

    @Test fun longConversationRemainsReadableAfterFailedWrite() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "phase05-storage-").toFile()
        val context = object : ContextWrapper(app) { override fun getFilesDir() = directory }
        try {
            val chat = Conversation(title = "Long test", messages = List(600) {
                Message(user = it % 2 == 0, text = "Fixture $it ".repeat(40), incomplete = it == 599)
            })
            val data = Snapshot(conversations = listOf(chat), activeId = chat.id)
            LocalStore(context).write(data)
            val blocked = File(directory, "nitelm-state-v1.json.new")
            assertTrue(blocked.mkdir())
            val failure = runCatching { LocalStore(context).write(Snapshot()) }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertEquals(data, LocalStore(context).read())
            blocked.delete()
            LocalStore(context).write(data.copy(activeId = null))
            assertNull(LocalStore(context).read().activeId)
        } finally {
            directory.deleteRecursively()
        }
    }
}
