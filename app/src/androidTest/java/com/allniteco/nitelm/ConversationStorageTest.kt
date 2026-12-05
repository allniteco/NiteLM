package com.allniteco.nitelm

import android.content.ContextWrapper
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Snapshot
import com.allniteco.nitelm.core.appendMarkdownTo
import com.allniteco.nitelm.core.exportMarkdown
import java.io.File
import java.io.IOException
import java.nio.file.Files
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
