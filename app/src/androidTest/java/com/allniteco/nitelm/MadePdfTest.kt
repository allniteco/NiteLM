package com.allniteco.nitelm

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.FileType
import com.allniteco.nitelm.ui.makeFile
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** PDFs are drawn by Android itself, so only a device can tell whether they open. The file stays in the cache to look at. */
@RunWith(AndroidJUnit4::class)
class MadePdfTest {
    @Test fun aLongAnswerBecomesPagesWithWordsOnEach() {
        val part = "## Evaporation\n\nWater at the surface **warms in the sun** and rises as vapour. " + "It cools, gathers into clouds and falls again as rain or snow. ".repeat(12) +
            "\n\n- Rivers carry it back to the sea\n- Some of it sinks into the ground\n  - and feeds wells\n\n1. Collect\n2. Measure\n\n"
        val text = "# The water cycle\n\n" + part + "| Place | Share | Notes |\n|---|---:|---|\n| Oceans | 96.5% | Salt water, too salty to drink without treatment |\n| Ice | 1.7% | Poles and glaciers |\n\n" +
            "```python\nfor place in places:\n    print(place, \"a line of code that is much too long for one line of paper and has to go on in the next\")\n```\n\n> Every drop has been rain before.\n\n" +
            "পানি চক্র একটি অবিরাম প্রক্রিয়া।\n\n" + part.repeat(4)
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "made-test.pdf").apply { writeBytes(makeFile(text, FileType.pdf)) }
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            assertTrue("${pdf.pageCount} pages", pdf.pageCount in 3..8)
            for (i in 0 until pdf.pageCount) pdf.openPage(i).use { page ->
                val picture = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                val dark = (0 until page.height).filter { y -> (0 until page.width).any { x -> Color.luminance(picture.getPixel(x, y)) < .4f } }
                val sides = (0 until page.height).any { y -> listOf(4, page.width - 5).any { x -> Color.luminance(picture.getPixel(x, y)) < .4f } }
                assertTrue("page $i holds ${dark.size} rows of ink", dark.size > 20)
                assertTrue("page $i runs over its edge", !sides && dark.last() < page.height - 10)
            }
        }
    }
}
