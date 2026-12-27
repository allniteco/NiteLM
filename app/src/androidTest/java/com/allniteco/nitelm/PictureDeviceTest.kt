package com.allniteco.nitelm

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.*
import com.allniteco.nitelm.distribution.ModelCatalog
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PictureDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val shots = File(app.cacheDir, "camera").apply { mkdirs() }
    private val root = File(app.cacheDir, "pictures-${UUID.randomUUID()}").apply { mkdirs() }

    @After fun clean() { root.deleteRecursively(); shots.deleteRecursively() }

    private fun shared(name: String, write: (File) -> Unit): Uri =
        FileProvider.getUriForFile(app, "${app.packageName}.camera", File(shots, name).also(write))

    private fun File.keep(picture: Bitmap, format: Bitmap.CompressFormat) = outputStream().use { picture.compress(format, 95, it) }

    @Test fun picturesAreKeptUprightSmallAndWithoutTheirPlace() {
        val out = File(root, "out.jpg")
        savePicture(app, shared("clear.png") { it.keep(Bitmap.createBitmap(3200, 1600, Bitmap.Config.ARGB_8888), Bitmap.CompressFormat.PNG) }, out)
        BitmapFactory.decodeFile(out.path).let {
            assertEquals(1600 to 800, it.width to it.height)
            assertTrue("Clear parts are white, not black", Color.red(it.getPixel(5, 5)) > 250)
        }
        // Lying on its side, as phones save upright photos, and marked with a place.
        savePicture(app, shared("side.jpg") { file ->
            file.keep(Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).also { Canvas(it).drawRect(0f, 0f, 200f, 200f, Paint().apply { color = Color.RED }) }, Bitmap.CompressFormat.JPEG)
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, "6")
                setAttribute(ExifInterface.TAG_GPS_LATITUDE, "24/1,22/1,0/1"); setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
                saveAttributes()
            }
        }, out)
        BitmapFactory.decodeFile(out.path).let {
            assertEquals(200 to 400, it.width to it.height)
            assertTrue("The left half is now the top", Color.red(it.getPixel(100, 50)) > 200 && Color.red(it.getPixel(100, 350)) < 60)
        }
        assertNull(ExifInterface(out.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        val broken = runCatching { savePicture(app, shared("broken.jpg") { it.writeText("no picture") }, File(root, "none.jpg")) }.exceptionOrNull()
        assertTrue("$broken", broken is IOException && broken.message == "This picture could not be opened")
        assertFalse(File(root, "none.jpg").exists())
    }

    private fun phone(name: String) = object : ContextWrapper(app) {
        private val files = File(root, name).apply { mkdirs() }
        override fun getFilesDir() = files
    }

    @Test fun aPictureStaysWithItsChatThroughABackupUntilItIsRemoved() = runBlocking {
        val here = phone("here")
        val library = Library(here, this) { fail(it) }.apply { load() }
        library.add(shared("cat.png") { it.keep(Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888), Bitmap.CompressFormat.PNG) }, "chat", null)
        withTimeout(10_000) { while (library.state.value.documents.isEmpty()) delay(20) }
        val kept = library.state.value.documents.single()
        assertEquals("cat.jpg", kept.name)
        assertTrue(kept.picture)
        assertNotNull(library.picture(kept.id))
        assertFalse("The camera's own copy is gone", File(shots, "cat.png").exists())

        val zip = Uri.fromFile(File(root, "backup.zip"))
        val chats = Snapshot(listOf(Conversation("chat").appendUser("", listOf(SentFile(kept.id, kept.name)))), Preferences())
        writeBackup(here, zip, chats, library)
        val there = Library(phone("there"), this) { fail(it) }.apply { load() }
        assertTrue(readBackup(app, zip, there).conversations.single().messages.single().files.single().picture)
        assertArrayEquals(library.picture(kept.id)!!.readBytes(), there.picture(kept.id)!!.readBytes())

        val file = library.picture(kept.id)!!
        library.remove(kept.id)
        withTimeout(10_000) { while (file.exists()) delay(20) }
    }

    private fun note(vararg lines: String) = File(root, "${lines[0].hashCode()}.jpg").also { file ->
        file.keep(Bitmap.createBitmap(480, 224, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                drawColor(Color.WHITE)
                val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; color = Color.BLACK }
                lines.forEachIndexed { i, line -> drawText(line, 24f, 80f * (i + 1), ink) }
            }
        }, Bitmap.CompressFormat.JPEG)
    }

    /** Needs the 0.8B model and its picture part in the app's own storage; skipped without them. */
    @Test fun theModelReadsAPictureAndTheQuestionsAfterIt() = runBlocking {
        val models = ModelRepository(app)
        val model = models.installed().firstOrNull { it.sha256 == ModelRepository.REFERENCE_SHA && models.eyes(it) != null }
        assumeTrue("The model with its picture part is not installed", model != null)
        assertTrue("Its picture part is not listed as a model", models.installed().none { it.sha256 == ModelCatalog.eyes[model!!.sha256]!!.sha256 })
        val picture = note("Exam in room 417", "Bring a calculator")
        val greedy = Preferences(context = 2048, outputTokens = 40, temperature = 0f, threads = 2)
        val first = Message(user = true, text = "Which room is the exam in?", files = listOf(SentFile("p", "p.jpg")))
        suspend fun NativeEngine.ask(history: List<Message>, sees: Boolean = true): String {
            arm()
            val answer = StringBuilder()
            generate(GenerationRequest(history.last().asked, Mode.Adaptive, history, greedy, files = true,
                eyes = if (sees) models.eyes(model!!) else null, picture = { picture })).collect { if (it is GenerationEvent.Delta) answer.append(it.text) }
            return answer.toString()
        }
        val engine = NativeEngine(app)
        try {
            assertTrue(engine.load(models.file(model!!), true, 2048))
            val room = engine.ask(listOf(first))
            assertTrue(room, "417" in room)
            val history = listOf(first, Message(user = false, text = room), Message(user = true, text = "What should I bring?"))
            val bring = engine.ask(history)
            assertTrue(bring, bring.contains("calculator", true))
            // After a picture, plain chat still works, and nothing of the picture is left in its memory.
            val plain = engine.ask(listOf(Message(user = true, text = "What is the capital of France?")), sees = false)
            assertTrue(plain, "Paris" in plain)
        } finally { engine.shutdown() }
    }

    /** What phones with 6 GB or more do. Asked of the native engine itself, because NativeEngine keeps nothing on a smaller device. */
    @Test fun aKeptPictureIsNotReadAgainAndNeverMixedUpWithAnother() = runBlocking {
        val models = ModelRepository(app)
        val model = models.installed().firstOrNull { it.sha256 == ModelRepository.REFERENCE_SHA && models.eyes(it) != null }
        assumeTrue("The model with its picture part is not installed", model != null)
        val exam = note("Exam in room 417", "Bring a calculator")
        val other = note("Exam in room 902", "Bring a dictionary")
        val id = NativeBridge.create()
        try {
            assertTrue(NativeBridge.load(id, models.file(model!!).path.encodeToByteArray()))
            NativeBridge.setTrace(id, true)
            fun ask(picture: File, keep: Boolean, vararg messages: String): Triple<String, List<Float>, Long> {
                val start = SystemClock.elapsedRealtime()
                NativeBridge.prepare(id, messages.map { it.encodeToByteArray() }.toTypedArray(), 2048, 24, 2, 0f, 1f, 0f, 1, 1, false, false,
                    models.eyes(model)!!.path.encodeToByteArray(), arrayOf(picture.path.encodeToByteArray()), 1024)
                val read = SystemClock.elapsedRealtime() - start
                val answer = generateSequence { NativeBridge.next(id) }.fold(ByteArray(0)) { all, piece -> all + piece }.decodeToString()
                return Triple(answer, NativeBridge.traced(id).toList(), read).also { NativeBridge.end(id, keep) }
            }
            val follow = arrayOf("sYou are helpful.", "pWhich room is the exam in?", "aRoom 417.", "uWhat should I bring?")
            val fresh = ask(exam, false, *follow)
            val first = ask(exam, true, *follow.copyOf(2).requireNoNulls())
            assertTrue(first.first, "417" in first.first)
            assertTrue("The place after the picture is kept", NativeBridge.checkpointTokens(id) > 0)
            val resumed = ask(exam, true, *follow)
            assertEquals("Every word and its score are the same as when all is read again", fresh.first to fresh.second, resumed.first to resumed.second)
            assertTrue("Read in ${resumed.third} ms, from scratch in ${fresh.third} ms", resumed.third * 4 < fresh.third * 3)
            val swapped = ask(other, true, *follow.copyOf(2).requireNoNulls())
            assertTrue("The other picture is the one read: ${swapped.first}", "902" in swapped.first)
        } finally { NativeBridge.destroy(id) }
    }
}
