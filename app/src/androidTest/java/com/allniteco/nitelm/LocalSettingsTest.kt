package com.allniteco.nitelm

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.Snapshot
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalSettingsTest {
    @Test fun personalizationPersistsWithoutChangingConversations() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "local-settings").toFile()
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir(): File = directory
        }
        try {
            val starter = Snapshot(conversations = listOf(Conversation(title = "Local test")))
            LocalStore(isolated).write(starter)
            assertEquals(Preferences(), LocalStore(isolated).read().preferences)
            val updated = starter.copy(preferences = starter.preferences.copy(
                localName = "Local User",
                customInstructions = "Use short paragraphs.",
                useChatContext = false,
            ))
            LocalStore(isolated).write(updated)
            assertEquals(updated, LocalStore(isolated).read())
        } finally {
            directory.deleteRecursively()
        }
    }
}
