package com.allniteco.nitelm

import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.Document
import com.allniteco.nitelm.core.LibraryData
import com.allniteco.nitelm.core.MOST_PICTURES
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.SentFile
import com.allniteco.nitelm.core.pictureTokens
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.ModelCatalog
import org.junit.Assert.*
import org.junit.Test

class PictureTest {
    private val photo = SentFile("1", "holiday.jpg")
    private val report = SentFile("2", "report.pdf")

    @Test fun aPictureWithoutWordsAsksWhatIsInIt() {
        fun asked(text: String, vararg files: SentFile) = Message(user = true, text = text, files = files.toList()).asked
        assertTrue(asked("", photo).startsWith("What is in this picture?"))
        assertTrue(asked("", photo, photo.copy(id = "3")).startsWith("What is in each of these pictures?"))
        assertTrue("A file is still summed up", asked("", report).startsWith("What is this file about?"))
        assertTrue(asked("", photo, report).startsWith("What are these files about?"))
        assertEquals("How much is it?", asked("How much is it?", photo))
    }

    @Test fun picturesWaitLikeFilesButAreNotSearchedForText() {
        val chat = Conversation("chat")
        val library = LibraryData(documents = listOf(photo, report).map { Document(it.id, it.name, null, setOf("chat"), 0) })
        assertEquals(listOf("1", "2"), library.waitingFor(chat).map { it.id })
        assertEquals(listOf("2"), library.documentsFor(chat).map { it.id })
    }

    @Test fun severalPicturesShareTheRoomOfTwo() = assertEquals(listOf(0, 512, 512, 341, 256), (0..MOST_PICTURES).map(::pictureTokens))

    @Test fun eachPicturePartIsPinnedToItsModel() {
        assertEquals(ModelCatalog.artifacts.take(3).map { it.sha256 }, ModelCatalog.eyes.keys.toList())
        ModelCatalog.eyes.forEach { (model, part) ->
            val owner = ModelCatalog.artifacts.single { it.sha256 == model }
            assertTrue(ModelArtifact.valid(part))
            assertTrue("Made for that size", part.repository.endsWith("/Qwen3.5-${owner.parameters}-GGUF") && "Qwen3.5-${owner.parameters}" in part.filename)
            assertTrue("8 bits: F16 is read more than twice as slowly on phones", "mmproj" in part.filename && part.filename.endsWith("Q8_0.gguf"))
            assertTrue("Never offered as a model to chat with", ModelCatalog.artifacts.none { it.sha256 == part.sha256 })
        }
        assertEquals(3, ModelCatalog.eyes.values.map { it.sha256 }.distinct().size)
    }
}
