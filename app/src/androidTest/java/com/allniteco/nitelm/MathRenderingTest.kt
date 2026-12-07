package com.allniteco.nitelm

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.ThemeChoice
import com.allniteco.nitelm.ui.NiteTheme
import com.allniteco.nitelm.ui.RichText
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Renders answers full of notation and saves each as a picture (files/math/) for review. */
class MathRenderingTest {
    @get:Rule val compose = createComposeRule()

    private val samples = listOf(
        "inline" to """Newton's second law is ${'$'}F_{\text{net}} = m \cdot a${'$'}, measured in ${'$'}\mathrm{kg \cdot m/s^2}${'$'}. Energy: ${'$'}E = mc^2${'$'}, ${'$'}\vec{p} = m\vec{v}${'$'} and ${'$'}\frac{dp}{dt}${'$'}. Primes ${'$'}f'(x) = 2x${'$'}, ${'$'}(A - A')${'$'}, ${'$'}f''${'$'} and powers ${'$'}AX^2 + f^2${'$'}. It costs ${'$'}5 and ${'$'}10.""",
        "display" to "\$\$\\sum F = \\frac{d\\vec{p}}{dt} = m\\frac{d^2 x}{dt^2}$$\n\n" +
            "\\[ x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a} \\]\n\n" +
            "\$\$\\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}$$\n\n" +
            "\$\$\\lim_{n \\to \\infty} \\left(1 + \\frac{1}{n}\\right)^n = e\$\$",
        "structures" to "\$\$\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}^{-1} = \\frac{1}{ad - bc}\\begin{bmatrix} d & -b \\\\ -c & a \\end{bmatrix}$$\n\n" +
            "\$\$f(x) = \\begin{cases} x^2 & x \\ge 0 \\\\ -x & \\text{otherwise} \\end{cases}$$\n\n" +
            "\$\$\\nabla \\times \\mathbf{E} = -\\frac{\\partial \\mathbf{B}}{\\partial t}, \\quad \\oint_C \\vec{F} \\cdot d\\vec{r}$$\n\n" +
            "\$\$\\sqrt[3]{x+1} \\neq \\hat{x} + \\bar{y} + \\tilde{z} + \\dot{q} + \\ddot{q}, \\; \\binom{n}{k} = \\frac{n!}{k!(n-k)!}$$\n\n" +
            "\$\$\\begin{aligned} v &= u + at \\\\ s &= ut + \\tfrac{1}{2}at^2 \\\\ v^2 &= u^2 + 2as \\end{aligned}\$\$",
        "table" to "| Law | Formula | Units |\n|:---|:---:|---:|\n| Second law<br>(motion) | ${'$'}F = ma${'$'} | ${'$'}\\mathrm{N}${'$'} |\n" +
            "| Gravitation | ${'$'}F = G\\frac{m_1 m_2}{r^2}${'$'} | N |\n| Momentum | ${'$'}p = mv${'$'} | kg·m/s |\n| Norm | ${'$'}|\\vec{v}|${'$'} | <script>n/a</script> |\n\n" +
            "---\n**Kinetic energy** ${'$'}K = \\tfrac{1}{2}mv^2${'$'}, x<sup>2</sup>, H<sub>2</sub>O, &alpha; &amp; \\$3.",
    )

    @Test fun rendersNotation() {
        var text by mutableStateOf(samples.first().second)
        compose.setContent {
            NiteTheme(Preferences(theme = ThemeChoice.Dark)) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp).testTag("sheet")) {
                    RichText(text)
                }
            }
        }
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "math").apply { mkdirs() }
        samples.forEach { (name, sample) ->
            text = sample
            compose.waitForIdle()
            val bitmap = compose.onNodeWithTag("sheet").captureToImage().asAndroidBitmap()
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** The reasoning timeline sizes its rows by intrinsics; tables and equations inside it must not crash. */
    @Test fun notationInsideIntrinsicRow() {
        compose.setContent {
            NiteTheme(Preferences(theme = ThemeChoice.Dark)) {
                Row(Modifier.height(IntrinsicSize.Min).testTag("row")) { RichText(samples.last().second + "\n\n" + samples[1].second) }
            }
        }
        compose.onNodeWithTag("row").captureToImage()
    }
}