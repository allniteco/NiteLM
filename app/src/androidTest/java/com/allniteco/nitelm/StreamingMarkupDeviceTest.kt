package com.allniteco.nitelm

import com.allniteco.nitelm.ui.MarkdownKind
import com.allniteco.nitelm.ui.inlineMarkup
import com.allniteco.nitelm.ui.markdownBlocks
import com.allniteco.nitelm.ui.parseTex
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Streaming text arrives a token at a time; every prefix is parsed on the main thread, so each must be quick. */
@RunWith(AndroidJUnit4::class)
class StreamingMarkupDeviceTest {
    private val reasoning = """
Thinking Process:

1.  **Analyze the Request:** The user is asking for the derivative of the tangent function (${'$'}\tan(x)${'$'}) with respect to ${'$'}x${'$'}, i.e., ${'$'}\frac{d}{dx} [\tan x]${'$'}. This follows a conversation pattern where the user has been testing derivatives of standard trigonometric functions (sin, cos).

2.  **Recall the Rule:** ${'$'}\frac{d}{dx}[\tan x] = \sec^2 x${'$'}. Alternatively ${'$'}\frac{1}{\cos^2 x}${'$'} or ${'$'}1 + \tan^2 x${'$'}.

3.  **Derivation (Quotient Rule):**
    *   ${'$'}\tan x = \frac{\sin x}{\cos x}${'$'}
    *   ${'$'}\frac{d}{dx}\left(\frac{u}{v}\right) = \frac{u'v - uv'}{v^2}${'$'}
    *   ${'$'}${'$'}\frac{d}{dx}[\tan x] = \frac{\cos x \cdot \cos x - \sin x \cdot (-\sin x)}{\cos^2 x} = \frac{\cos^2 x + \sin^2 x}{\cos^2 x} = \frac{1}{\cos^2 x} = \sec^2 x${'$'}${'$'}
    *   \[ \sin^2 x + \cos^2 x = 1 \]

4.  **Format:** | Function | Derivative |
|---|---|
| ${'$'}\sin x${'$'} | ${'$'}\cos x${'$'} |
| ${'$'}\tan x${'$'} | ${'$'}\sec^2 x${'$'} |
""".trimIndent()

    @Test fun everyPrefixParsesQuickly() {
        var worst = 0L
        // The first pass warms the JIT; the second is measured.
        for (pass in 0..1) for (end in 1..reasoning.length) {
            val text = reasoning.substring(0, end)
            val start = System.nanoTime()
            markdownBlocks(text).forEach { block ->
                when (block.kind) {
                    MarkdownKind.Math -> parseTex(block.text)
                    else -> inlineMarkup(block.text).math.forEach { parseTex(it.tex) }
                }
            }
            if (pass == 1) worst = maxOf(worst, System.nanoTime() - start)
        }
        assertTrue("slowest prefix took ${worst / 1_000_000} ms", worst < 100_000_000)
    }
}
