package com.allniteco.nitelm

import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Snapshot
import com.allniteco.nitelm.core.beforeEdit
import com.allniteco.nitelm.core.spokenParts
import com.allniteco.nitelm.core.toKeep
import com.allniteco.nitelm.core.withRestored
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFeaturesTest {
    private val chat = Conversation(id = "chat", title = "Trip", messages = listOf(Message("q1", true, "Where to?"), Message("a1", false, "Rome"),
        Message("q2", true, "Whn?"), Message("a2", false, "May")))

    @Test fun editingTheLastQuestionReplacesIt() {
        val before = chat.beforeEdit("q2")!!
        assertEquals("chat", before.id)
        assertEquals(listOf("q1", "a1"), before.messages.map { it.id })
    }

    @Test fun editingAnEarlierQuestionKeepsWhatFollowedInTheOriginal() {
        val before = chat.beforeEdit("q1")!!
        assertNotEquals("chat", before.id)
        assertEquals("chat", before.parentId)
        assertEquals("Trip", before.title)
        assertTrue(before.messages.isEmpty())
        assertNull("answers are not edited", chat.beforeEdit("a1"))
        assertNull(chat.beforeEdit("gone"))
    }

    @Test fun temporaryChatsNeverReachTheDisk() {
        val secret = Conversation(id = "secret", temporary = true)
        val kept = Snapshot(listOf(chat, secret), activeId = "secret").toKeep()
        assertEquals(listOf("chat"), kept.conversations.map { it.id })
        assertNull(kept.activeId)
        assertEquals("chat", Snapshot(listOf(chat), activeId = "chat").toKeep().activeId)
    }

    @Test fun restoringAddsWhatIsMissingAndChangesNothingElse() {
        val changed = chat.copy(title = "Changed since")
        val (all, added) = listOf(changed).withRestored(listOf(chat, Conversation(id = "old", title = "Old"), Conversation(id = "old", title = "Twice")))
        assertEquals(listOf("Changed since", "Old"), all.map { it.title })
        assertEquals(1, added)
    }

    @Test fun answersAreReadAloudInPartsTheVoiceCanTake() {
        val answer = "## Rome\n\n**Go in May.** See the [Forum](https://a.b).\n\n```kotlin\nval x = 1\n```\n- Eat well\n- Rest"
        assertEquals("Rome Go in May. See the Forum. Eat well Rest", spokenParts(answer, 500).joinToString(" "))
        val long = "One short sentence here. ".repeat(100)
        val parts = spokenParts(long, 200)
        assertTrue(parts.all { it.length <= 200 && it.endsWith(".") })
        assertEquals(long.trim(), parts.joinToString(" "))
        assertTrue("words without any stop", spokenParts("word ".repeat(200), 100).let { p -> p.size > 5 && p.all { it.length <= 100 } })
        assertEquals(emptyList<String>(), spokenParts("```\ncode only\n```", 200))
    }
}
