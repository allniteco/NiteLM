package com.allniteco.nitelm

import com.allniteco.nitelm.ui.BigOp
import com.allniteco.nitelm.ui.Fenced
import com.allniteco.nitelm.ui.Frac
import com.allniteco.nitelm.ui.Grid
import com.allniteco.nitelm.ui.Group
import com.allniteco.nitelm.ui.MarkdownBlock
import com.allniteco.nitelm.ui.MarkdownKind
import com.allniteco.nitelm.ui.Root
import com.allniteco.nitelm.ui.Scripts
import com.allniteco.nitelm.ui.Sym
import com.allniteco.nitelm.ui.TexNode
import com.allniteco.nitelm.ui.inlineMarkup
import com.allniteco.nitelm.ui.markdownBlocks
import com.allniteco.nitelm.ui.parseTex
import com.allniteco.nitelm.ui.tableCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MathMarkupTest {
    private fun items(tex: String) = (parseTex(tex) as Group).items

    private fun flat(node: TexNode): String = when (node) {
        is Sym -> node.text
        is Group -> node.items.joinToString("") { flat(it) }
        is Scripts -> flat(node.base) + (node.sup?.let { "^{" + flat(it) + "}" } ?: "") + (node.sub?.let { "_{" + flat(it) + "}" } ?: "")
        is Frac -> "(" + flat(node.num) + ")/(" + flat(node.den) + ")"
        is Root -> "√(" + flat(node.body) + ")"
        is Fenced -> node.left + flat(node.body) + node.right
        is BigOp -> node.symbol
        else -> "?"
    }

    @Test fun symbolsAndOperators() {
        assertEquals("F_{net}=m⋅a", flat(parseTex("""F_{\text{net}} = m \cdot a""")))
        assertEquals("∑F=(dp)/(dt)", flat(parseTex("""\sum F = \frac{dp}{dt}""")))
        assertEquals("ΣF_{x}=m⋅a_{x}⇒", flat(parseTex("""\Sigma F_x = m \cdot a_x \Rightarrow""")))
        assertEquals("kg⋅m/s^{2}", flat(parseTex("""kg \cdot m/s^2""")))
    }

    @Test fun scriptsTakeOneCharacterOrAGroup() {
        val (x, three) = items("x^23")
        assertEquals("x^{2}", flat(x))
        assertEquals("3", flat(three))
        assertEquals("x^{2}_{i}", flat(parseTex("x_i^2")))
        assertEquals("f^{′}", flat(parseTex("f'")))
    }

    @Test fun structures() {
        assertTrue(items("""\sqrt[3]{x+1}""").single() is Root)
        val fenced = items("""\left( \frac{a}{b} \right)""").single() as Fenced
        assertEquals("(" to ")", fenced.left to fenced.right)
        val matrix = items("""\begin{pmatrix} a & b \\ c & d \end{pmatrix}""").single() as Grid
        assertEquals(2, matrix.rows.size)
        assertEquals(2, matrix.rows[0].size)
        val cases = items("""f(x) = \begin{cases} 1 & x > 0 \\ 0 & \text{otherwise} \end{cases}""").last() as Grid
        assertEquals(2, cases.rows.size)
        assertEquals("→", flat(parseTex("""\rightarrow""")))
        assertEquals("∇×v", flat(parseTex("""\nabla \times \mathbf{v}""")))
    }

    @Test fun neverFailsOnBrokenInput() {
        listOf("""\frac{a""", "}{", """\left(""", """x^""", """\begin{matrix} a &""", """\unknowncmd{x}""", "\\", "{{{}").forEach {
            parseTex(it)
        }
        assertEquals("unknowncmdx", flat(parseTex("""\unknowncmd{x}""")))
    }

    @Test fun inlineMathIsFoundButMoneyIsNot() {
        assertEquals(listOf("F = ma"), inlineMarkup("Newton: \$F = ma\$ always.").math.map { it.tex })
        assertEquals(emptyList<String>(), inlineMarkup("It costs \$5 and \$10 today.").math.map { it.tex })
        assertEquals(listOf("x^2" to false, "E=mc^2" to true), inlineMarkup("\\(x^2\\) and \$\$E=mc^2\$\$").math.map { it.tex to it.display })
        assertEquals("Price: $3", inlineMarkup("""Price: \$3""").text.text)
        assertEquals("a\nb", inlineMarkup("a<br>b").text.text)
        // Stars between numbers are multiplication; emphasis still works around words.
        assertEquals("1610 (7*23) -> 7*2=14 and 2**3", inlineMarkup("1610 (7*23) -> 7*2=14 and 2**3").text.text)
        assertEquals("Law: bold and soft.", inlineMarkup("**Law**: **bold** and *soft*.").text.text)
        assertEquals("x2 and n/a", inlineMarkup("x<sup>2</sup> and <script>n/a</script>").text.text)
    }

    @Test fun blocksForDisplayMathTablesAndRules() {
        val text = "Intro\n$$\n\\frac{a}{b}\n$$\n| Law | Formula |\n|:---|:---:|\n| Second | \$F = ma\$ |\n| Norm | \$|x|\$ |\n---\n\\[ E = mc^2 \\]\nEnd"
        assertEquals(
            listOf(
                MarkdownBlock(MarkdownKind.Paragraph, "Intro"),
                MarkdownBlock(MarkdownKind.Math, "\\frac{a}{b}"),
                MarkdownBlock(MarkdownKind.Table, "| Law | Formula |\n|:---|:---:|\n| Second | \$F = ma\$ |\n| Norm | \$|x|\$ |"),
                MarkdownBlock(MarkdownKind.Rule, ""),
                MarkdownBlock(MarkdownKind.Math, "E = mc^2"),
                MarkdownBlock(MarkdownKind.Paragraph, "End"),
            ),
            markdownBlocks(text),
        )
        assertEquals(listOf("Norm", "\$|x|\$"), tableCells("| Norm | \$|x|\$ |"))
        assertEquals("1. Step", markdownBlocks("1.  Step").single().text)
        assertEquals(MarkdownKind.Math, markdownBlocks("\\begin{align}\na &= b \\\\\nc &= d\n\\end{align}").single().kind)
    }
}
