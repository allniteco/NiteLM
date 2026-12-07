package com.allniteco.nitelm.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

/*
 * NiteLM's own TeX math typesetter: models write LaTeX ($…$, $$…$$, \(…\), \[…\]) and it is drawn as real
 * notation, laid out the way TeX does it (atom spacing, stacked fractions, radicals, scripts, limits, sized
 * delimiters, matrices, accents). Anything it does not know is shown by name instead of being dropped.
 */

internal enum class Atom { Ord, Op, Bin, Rel, Open, Close, Punct, Inner }
internal enum class MathFace { Italic, Roman, Bold, BoldItalic }
internal enum class AccentKind { Hat, Check, Bar, Vec, Dot, DDot, Tilde, Under }
internal enum class GridAlign { Center, Left, Aligned }

internal sealed class TexNode { open val atom: Atom? get() = Atom.Ord }
internal class Sym(val text: String, override val atom: Atom, val face: MathFace) : TexNode()
internal class Group(val items: List<TexNode>) : TexNode()
internal class Scripts(val base: TexNode, val sup: TexNode?, val sub: TexNode?) : TexNode() {
    override val atom get() = base.atom
}
internal class Frac(val num: TexNode, val den: TexNode, val rule: Boolean = true, val forceLevel: Int? = null) : TexNode() {
    override val atom get() = Atom.Inner
}
internal class Root(val body: TexNode, val index: TexNode?) : TexNode()
internal class BigOp(val symbol: String, val word: Boolean, var limits: Boolean?) : TexNode() {
    override val atom get() = Atom.Op
}
internal class Fenced(val left: String, val body: TexNode, val right: String) : TexNode() {
    override val atom get() = Atom.Inner
}
internal class Grid(val rows: List<List<TexNode>>, val left: String, val right: String, val align: GridAlign) : TexNode() {
    override val atom get() = Atom.Inner
}
internal class Accent(val body: TexNode, val kind: AccentKind) : TexNode()
internal class Stack(val base: TexNode, val over: TexNode?, val under: TexNode?, override val atom: Atom) : TexNode()
internal class Space(val em: Float) : TexNode() { override val atom: Atom? get() = null }

// ---------------------------------------------------------------- Parsing

internal fun parseTex(source: String): TexNode = TexParser(source).parse()

private class TexParser(private val s: String) {
    private var i = 0

    fun parse(): TexNode = row(emptySet(), null)

    private fun at(token: String): Boolean {
        if (!s.startsWith(token, i)) return false
        // "\right" must not match "\rightarrow".
        return !(token.last().isLetter() && i + token.length < s.length && s[i + token.length].isLetter())
    }

    private fun row(stops: Set<String>, face: MathFace?): Group {
        val items = mutableListOf<TexNode>()
        while (i < s.length) {
            val c = s[i]
            if (c.isWhitespace()) { i++; continue }
            if (stops.any(::at)) break
            when {
                c == '^' || c == '_' -> {
                    i++
                    val arg = argument(face)
                    val base = items.removeLastOrNull() ?: Group(emptyList())
                    items += attach(base, c == '^', arg)
                }
                c == '\'' -> {
                    var n = 0
                    while (i < s.length && s[i] == '\'') { n++; i++ }
                    val base = items.removeLastOrNull() ?: Group(emptyList())
                    items += attach(base, true, Sym("′".repeat(n), Atom.Ord, MathFace.Roman))
                }
                at("\\limits") || at("\\nolimits") -> {
                    val on = at("\\limits")
                    i += if (on) 7 else 9
                    (items.lastOrNull() as? BigOp)?.limits = on
                }
                c == '}' || c == '&' || c == ']' && "]" !in stops -> i++ // stray: skip
                at("\\\\") -> i += 2
                else -> atom(face)?.let { items += it }
            }
        }
        return Group(items)
    }

    private fun attach(base: TexNode, sup: Boolean, arg: TexNode): TexNode = when {
        base is Scripts && sup && base.sup == null -> Scripts(base.base, arg, base.sub)
        base is Scripts && !sup && base.sub == null -> Scripts(base.base, base.sup, arg)
        sup -> Scripts(base, arg, null)
        else -> Scripts(base, null, arg)
    }

    private fun skipSpace() { while (i < s.length && s[i].isWhitespace()) i++ }

    /** One argument: a braced group, a command, or a single character (TeX's x^23 is x² followed by 3). */
    private fun argument(face: MathFace?): TexNode {
        skipSpace()
        if (i >= s.length) return Group(emptyList())
        return when (s[i]) {
            '{' -> braced(face)
            '\\' -> atom(face) ?: Group(emptyList())
            else -> char(s[i++], face)
        }
    }

    private fun braced(face: MathFace?): Group {
        i++ // {
        val group = row(setOf("}"), face)
        if (i < s.length && s[i] == '}') i++
        return group
    }

    /** Raw text of a braced argument, for \text and environment names. */
    private fun raw(): String {
        skipSpace()
        if (i >= s.length) return ""
        if (s[i] != '{') return s[i++].toString()
        var depth = 0
        val start = i + 1
        while (i < s.length) {
            when (s[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) { i++; return s.substring(start, i - 1) }
                '\\' -> i++
            }
            i++
        }
        return s.substring(start)
    }

    private fun atom(face: MathFace?): TexNode? {
        val c = s[i]
        return when {
            c == '{' -> braced(face)
            c == '\\' -> command(face)
            c.isDigit() || (c == '.' && i + 1 < s.length && s[i + 1].isDigit()) -> {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.' && i + 1 < s.length && s[i + 1].isDigit())) i++
                Sym(s.substring(start, i), Atom.Ord, if (face == MathFace.Bold || face == MathFace.BoldItalic) MathFace.Bold else MathFace.Roman)
            }
            else -> char(s[i++], face)
        }
    }

    private fun char(c: Char, face: MathFace?): TexNode = when {
        c in 'a'..'z' || c in 'A'..'Z' -> Sym(c.toString(), Atom.Ord, face ?: MathFace.Italic)
        c in 'α'..'ω' -> Sym(c.toString(), Atom.Ord, face ?: MathFace.Italic)
        c == '+' -> Sym("+", Atom.Bin, MathFace.Roman)
        c == '-' || c == '−' -> Sym("−", Atom.Bin, MathFace.Roman)
        c == '*' -> Sym("∗", Atom.Bin, MathFace.Roman)
        c == '=' || c == '<' || c == '>' || c == ':' -> Sym(c.toString(), Atom.Rel, MathFace.Roman)
        c == ',' || c == ';' -> Sym(c.toString(), Atom.Punct, MathFace.Roman)
        c == '(' || c == '[' -> Sym(c.toString(), Atom.Open, MathFace.Roman)
        c == ')' || c == ']' || c == '!' || c == '?' -> Sym(c.toString(), Atom.Close, MathFace.Roman)
        c == '~' -> Space(.33f)
        c in RELATION_CHARS -> Sym(c.toString(), Atom.Rel, MathFace.Roman)
        c in BINARY_CHARS -> Sym(c.toString(), Atom.Bin, MathFace.Roman)
        else -> Sym(c.toString(), Atom.Ord, if (face == MathFace.Bold || face == MathFace.BoldItalic) MathFace.Bold else MathFace.Roman)
    }

    private fun command(face: MathFace?): TexNode? {
        i++ // backslash
        if (i >= s.length) return Sym("\\", Atom.Ord, MathFace.Roman)
        if (!s[i].isLetter()) {
            val c = s[i++]
            return when (c) {
                ',' -> Space(3 / 18f)
                ':', '>' -> Space(4 / 18f)
                ';' -> Space(5 / 18f)
                '!' -> Space(-3 / 18f)
                ' ' -> Space(.33f)
                '{' -> Sym("{", Atom.Open, MathFace.Roman)
                '}' -> Sym("}", Atom.Close, MathFace.Roman)
                '|' -> Sym("‖", Atom.Ord, MathFace.Roman)
                else -> Sym(c.toString(), Atom.Ord, MathFace.Roman)
            }
        }
        val start = i
        while (i < s.length && s[i].isLetter()) i++
        val name = s.substring(start, i)
        return when (name) {
            "frac", "cfrac" -> Frac(argument(face), argument(face))
            "dfrac" -> Frac(argument(face), argument(face), forceLevel = 0)
            "tfrac" -> Frac(argument(face), argument(face), forceLevel = 1)
            "binom", "dbinom", "tbinom", "choose" -> Fenced("(", Frac(argument(face), argument(face), rule = false), ")")
            "sqrt" -> {
                skipSpace()
                val index = if (i < s.length && s[i] == '[') {
                    i++
                    row(setOf("]"), face).also { if (i < s.length && s[i] == ']') i++ }
                } else null
                Root(argument(face), index)
            }
            "left" -> {
                val left = delimiter()
                val body = row(setOf("\\right"), face)
                val right = if (at("\\right")) { i += 6; delimiter() } else ""
                Fenced(left, body, right)
            }
            "right" -> { delimiter(); null }
            "middle", "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr", "biggl", "biggr", "Biggl", "Biggr",
            "bigm", "Bigm" -> {
                val d = delimiter()
                Sym(d, if (name.endsWith("l")) Atom.Open else if (name.endsWith("r")) Atom.Close else Atom.Ord, MathFace.Roman)
            }
            "begin" -> environment(raw(), face)
            "end" -> { raw(); null }
            "text", "textrm", "textnormal", "textsf", "texttt", "mbox", "hbox", "textup" -> Sym(textOf(raw()), Atom.Ord, MathFace.Roman)
            "textit", "emph" -> Sym(textOf(raw()), Atom.Ord, MathFace.Italic)
            "textbf" -> Sym(textOf(raw()), Atom.Ord, MathFace.Bold)
            "mathrm", "rm", "mathsf", "mathtt", "mathup", "upright" -> argument(MathFace.Roman)
            "mathbf", "bf" -> argument(MathFace.Bold)
            "boldsymbol", "bm", "pmb" -> argument(MathFace.BoldItalic)
            "mathit", "it" -> argument(MathFace.Italic)
            "mathbb", "Bbb" -> styled(argument(MathFace.Roman), ::doubleStruck)
            "mathcal", "mathscr" -> styled(argument(MathFace.Roman), ::script)
            "mathfrak" -> styled(argument(MathFace.Roman), ::fraktur)
            "operatorname" -> BigOp(textOf(raw()), word = true, limits = false)
            "hat", "widehat" -> Accent(argument(face), AccentKind.Hat)
            "check" -> Accent(argument(face), AccentKind.Check)
            "bar", "overline", "overbrace" -> Accent(argument(face), AccentKind.Bar)
            "vec", "overrightarrow" -> Accent(argument(face), AccentKind.Vec)
            "dot" -> Accent(argument(face), AccentKind.Dot)
            "ddot" -> Accent(argument(face), AccentKind.DDot)
            "tilde", "widetilde" -> Accent(argument(face), AccentKind.Tilde)
            "underline", "underbrace" -> Accent(argument(face), AccentKind.Under)
            "overset", "stackrel" -> { val over = argument(face); Stack(argument(face), over, null, Atom.Rel) }
            "underset" -> { val under = argument(face); Stack(argument(face), null, under, Atom.Rel) }
            "not" -> {
                skipSpace()
                val next = if (i < s.length) atom(face) else null
                Sym(((next as? Sym)?.text ?: "") + "̸", Atom.Rel, MathFace.Roman)
            }
            "pmod" -> Group(listOf(Space(.6f), Sym("(mod", Atom.Ord, MathFace.Roman), Space(.3f), argument(face), Sym(")", Atom.Close, MathFace.Roman)))
            "bmod", "mod" -> Sym("mod", Atom.Bin, MathFace.Roman)
            "quad" -> Space(1f)
            "qquad" -> Space(2f)
            "enspace" -> Space(.5f)
            "thinspace" -> Space(3 / 18f)
            "medspace" -> Space(4 / 18f)
            "thickspace" -> Space(5 / 18f)
            "hspace", "hspace*", "kern", "mkern" -> { raw(); Space(.5f) }
            "displaystyle", "textstyle", "scriptstyle", "scriptscriptstyle", "nonumber", "notag", "limits", "nolimits",
            "allowbreak", "nobreak" -> null
            "label", "tag", "color", "phantom", "vphantom", "hphantom" -> { raw(); null }
            "textcolor", "colorbox" -> { raw(); argument(face) }
            "boxed", "fbox" -> argument(face)
            in BIG_OPERATORS -> BigOp(BIG_OPERATORS.getValue(name), word = false, limits = if (BIG_OPERATORS.getValue(name) in INTEGRALS) false else null)
            in FUNCTIONS -> BigOp(name, word = true, limits = if (name in LIMIT_FUNCTIONS) null else false)
            else -> SYMBOLS[name]?.let { (text, atom) ->
                val italic = text.length == 1 && text[0] in 'α'..'ω' && face == null
                Sym(text, atom, if (italic) MathFace.Italic else if (face == MathFace.Bold || face == MathFace.BoldItalic) MathFace.Bold else MathFace.Roman)
            } ?: Sym(name, Atom.Ord, MathFace.Roman) // unknown: shown by name rather than lost
        }
    }

    private fun delimiter(): String {
        skipSpace()
        if (i >= s.length) return ""
        if (s[i] == '\\') {
            i++
            if (i < s.length && !s[i].isLetter()) return when (s[i++]) { '{' -> "{"; '}' -> "}"; '|' -> "‖"; else -> "" }
            val start = i
            while (i < s.length && s[i].isLetter()) i++
            return DELIMITERS[s.substring(start, i)] ?: ""
        }
        return when (val c = s[i++]) { '.' -> ""; '<' -> "⟨"; '>' -> "⟩"; else -> c.toString() }
    }

    private fun environment(name: String, face: MathFace?): TexNode? {
        val env = name.removeSuffix("*")
        val end = "\\end"
        if (env in setOf("equation", "displaymath", "math")) {
            val body = row(setOf(end), face)
            if (at(end)) { i += end.length; raw() }
            return body
        }
        if (env == "array" || env == "alignat" || env == "tabular") raw() // column spec
        val rows = mutableListOf<List<TexNode>>()
        var cells = mutableListOf<TexNode>()
        while (i < s.length) {
            cells += row(setOf("&", "\\\\", end), face)
            when {
                at("&") -> i++
                at("\\\\") -> {
                    i += 2
                    skipSpace()
                    if (i < s.length && s[i] == '[') { while (i < s.length && s[i] != ']') i++; i++ }
                    rows += cells; cells = mutableListOf()
                }
                else -> { if (at(end)) { i += end.length; raw() }; break }
            }
        }
        if (cells.any { it !is Group || it.items.isNotEmpty() }) rows += cells
        val (left, right) = when (env) {
            "pmatrix" -> "(" to ")"
            "bmatrix" -> "[" to "]"
            "Bmatrix" -> "{" to "}"
            "vmatrix" -> "|" to "|"
            "Vmatrix" -> "‖" to "‖"
            "cases", "dcases" -> "{" to ""
            "rcases" -> "" to "}"
            else -> "" to ""
        }
        val align = when (env) {
            "cases", "dcases", "rcases" -> GridAlign.Left
            "aligned", "align", "alignat", "split", "eqnarray", "flalign" -> GridAlign.Aligned
            else -> GridAlign.Center
        }
        // In aligned equations the right side starts with its relation ("&= b"): it keeps its space on the left.
        val laid = if (align != GridAlign.Aligned) rows else rows.map { row ->
            row.mapIndexed { c, cell -> if (c % 2 == 1 && cell is Group) Group(listOf(Group(emptyList())) + cell.items) else cell }
        }
        return Grid(laid, left, right, align)
    }

    private fun textOf(raw: String) = raw.replace("\\%", "%").replace("\\$", "$").replace("\\&", "&").replace("\\_", "_")
        .replace("\\#", "#").replace("\\ ", " ").replace("~", " ").replace("\\,", " ").replace("$", "")

    private fun styled(node: TexNode, map: (Char) -> String?): TexNode = when (node) {
        is Sym -> Sym(node.text.map { map(it) ?: it.toString() }.joinToString(""), node.atom, MathFace.Roman)
        is Group -> Group(node.items.map { styled(it, map) })
        else -> node
    }
}

private fun cp(code: Int) = String(Character.toChars(code))

private fun doubleStruck(c: Char): String? = when (c) {
    'C' -> "ℂ"; 'H' -> "ℍ"; 'N' -> "ℕ"; 'P' -> "ℙ"; 'Q' -> "ℚ"; 'R' -> "ℝ"; 'Z' -> "ℤ"
    in 'A'..'Z' -> cp(0x1D538 + (c - 'A'))
    in 'a'..'z' -> cp(0x1D552 + (c - 'a'))
    in '0'..'9' -> cp(0x1D7D8 + (c - '0'))
    else -> null
}

private fun script(c: Char): String? = when (c) {
    'B' -> "ℬ"; 'E' -> "ℰ"; 'F' -> "ℱ"; 'H' -> "ℋ"; 'I' -> "ℐ"; 'L' -> "ℒ"; 'M' -> "ℳ"; 'R' -> "ℛ"
    'e' -> "ℯ"; 'g' -> "ℊ"; 'o' -> "ℴ"
    in 'A'..'Z' -> cp(0x1D49C + (c - 'A'))
    in 'a'..'z' -> cp(0x1D4B6 + (c - 'a'))
    else -> null
}

private fun fraktur(c: Char): String? = when (c) {
    'C' -> "ℭ"; 'H' -> "ℌ"; 'I' -> "ℑ"; 'R' -> "ℜ"; 'Z' -> "ℨ"
    in 'A'..'Z' -> cp(0x1D504 + (c - 'A'))
    in 'a'..'z' -> cp(0x1D51E + (c - 'a'))
    else -> null
}

private const val RELATION_CHARS = "≤≥≠≈≡→←⇒⇐⇔↔∈∉∋∝∼≃≅≪≫⊂⊃⊆⊇⟹⟸⟺↦⊥∥≲≳≔≜"
private const val BINARY_CHARS = "×÷±∓·⋅∘∪∩⊕⊗⊙∧∨∗⋆∖†"
private val INTEGRALS = setOf("∫", "∬", "∭", "∮", "∯")

private val BIG_OPERATORS = mapOf(
    "sum" to "∑", "prod" to "∏", "coprod" to "∐", "int" to "∫", "iint" to "∬", "iiint" to "∭", "oint" to "∮",
    "oiint" to "∯", "bigcup" to "⋃", "bigcap" to "⋂", "bigoplus" to "⨁", "bigotimes" to "⨂", "bigodot" to "⨀",
    "bigvee" to "⋁", "bigwedge" to "⋀", "bigsqcup" to "⨆", "biguplus" to "⨄",
)

private val FUNCTIONS = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "arccot", "sinh", "cosh", "tanh", "coth",
    "sech", "csch", "log", "ln", "lg", "exp", "det", "dim", "ker", "hom", "arg", "deg", "gcd", "lcm", "Pr", "min", "max",
    "sup", "inf", "lim", "liminf", "limsup", "sgn", "tr", "Tr", "rank", "erf", "span", "diag",
)
private val LIMIT_FUNCTIONS = setOf("lim", "liminf", "limsup", "max", "min", "sup", "inf", "det", "gcd", "Pr")

private val DELIMITERS = mapOf(
    "langle" to "⟨", "rangle" to "⟩", "lvert" to "|", "rvert" to "|", "vert" to "|", "lVert" to "‖", "rVert" to "‖",
    "Vert" to "‖", "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉", "lbrace" to "{", "rbrace" to "}",
    "lbrack" to "[", "rbrack" to "]", "backslash" to "\\", "uparrow" to "↑", "downarrow" to "↓",
)

private val SYMBOLS: Map<String, Pair<String, Atom>> = buildMap {
    fun put(atom: Atom, vararg pairs: Pair<String, String>) = pairs.forEach { (k, v) -> put(k, v to atom) }
    put(Atom.Ord,
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ϵ", "varepsilon" to "ε",
        "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ",
        "mu" to "μ", "nu" to "ν", "xi" to "ξ", "omicron" to "ο", "pi" to "π", "varpi" to "ϖ", "rho" to "ρ",
        "varrho" to "ϱ", "sigma" to "σ", "varsigma" to "ς", "tau" to "τ", "upsilon" to "υ", "phi" to "ϕ",
        "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ",
        "Upsilon" to "Υ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω", "varGamma" to "Γ", "varDelta" to "Δ",
        "infty" to "∞", "partial" to "∂", "nabla" to "∇", "forall" to "∀", "exists" to "∃", "nexists" to "∄",
        "emptyset" to "∅", "varnothing" to "∅", "hbar" to "ℏ", "hslash" to "ℏ", "ell" to "ℓ", "aleph" to "ℵ",
        "beth" to "ℶ", "wp" to "℘", "angle" to "∠", "measuredangle" to "∡", "triangle" to "△", "square" to "□",
        "blacksquare" to "■", "Box" to "□", "degree" to "°", "prime" to "′", "neg" to "¬", "lnot" to "¬",
        "top" to "⊤", "bot" to "⊥", "surd" to "√", "flat" to "♭", "sharp" to "♯", "natural" to "♮",
        "clubsuit" to "♣", "diamondsuit" to "♢", "heartsuit" to "♡", "spadesuit" to "♠", "therefore" to "∴",
        "because" to "∵", "checkmark" to "✓", "dag" to "†", "ddag" to "‡", "S" to "§", "P" to "¶",
        "copyright" to "©", "pounds" to "£", "euro" to "€", "yen" to "¥", "textdegree" to "°", "circledR" to "®",
        "imath" to "ı", "jmath" to "ȷ", "AA" to "Å", "Angstrom" to "Å", "angstrom" to "Å", "cdots" to "⋯",
        "ldots" to "…", "dots" to "…", "dotsc" to "…", "dotsb" to "⋯", "vdots" to "⋮", "ddots" to "⋱",
        "vert" to "|", "Vert" to "‖", "backslash" to "\\", "infin" to "∞", "Re" to "ℜ", "Im" to "ℑ",
        "complement" to "∁", "diameter" to "⌀", "mho" to "℧", "eth" to "ð", "star" to "⋆", "bigstar" to "★",
        "%" to "%", "textbackslash" to "\\", "lightning" to "↯", "micro" to "µ", "ohm" to "Ω", "celsius" to "℃",
    )
    put(Atom.Bin,
        "times" to "×", "div" to "÷", "cdot" to "⋅", "pm" to "±", "mp" to "∓", "ast" to "∗", "circ" to "∘",
        "bullet" to "∙", "oplus" to "⊕", "ominus" to "⊖", "otimes" to "⊗", "oslash" to "⊘", "odot" to "⊙",
        "wedge" to "∧", "land" to "∧", "vee" to "∨", "lor" to "∨", "cup" to "∪", "cap" to "∩", "setminus" to "∖",
        "smallsetminus" to "∖", "amalg" to "⨿", "dagger" to "†", "ddagger" to "‡", "uplus" to "⊎", "sqcup" to "⊔",
        "sqcap" to "⊓", "diamond" to "⋄", "triangleleft" to "◁", "triangleright" to "▷", "wr" to "≀", "cdotp" to "⋅",
        "centerdot" to "⋅", "ltimes" to "⋉", "rtimes" to "⋊", "boxplus" to "⊞", "boxtimes" to "⊠",
    )
    put(Atom.Rel,
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "neq" to "≠", "ne" to "≠", "approx" to "≈",
        "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "cong" to "≅", "propto" to "∝", "ll" to "≪", "gg" to "≫",
        "subset" to "⊂", "supset" to "⊃", "subseteq" to "⊆", "supseteq" to "⊇", "subsetneq" to "⊊",
        "supsetneq" to "⊋", "in" to "∈", "ni" to "∋", "notin" to "∉", "to" to "→", "rightarrow" to "→",
        "leftarrow" to "←", "gets" to "←", "Rightarrow" to "⇒", "Leftarrow" to "⇐", "leftrightarrow" to "↔",
        "Leftrightarrow" to "⇔", "iff" to "⟺", "implies" to "⟹", "impliedby" to "⟸", "mapsto" to "↦",
        "longmapsto" to "⟼", "longrightarrow" to "⟶", "longleftarrow" to "⟵", "Longrightarrow" to "⟹",
        "Longleftarrow" to "⟸", "longleftrightarrow" to "⟷", "Longleftrightarrow" to "⟺", "uparrow" to "↑",
        "downarrow" to "↓", "Uparrow" to "⇑", "Downarrow" to "⇓", "updownarrow" to "↕", "nearrow" to "↗",
        "searrow" to "↘", "swarrow" to "↙", "nwarrow" to "↖", "rightleftharpoons" to "⇌", "leftrightharpoons" to "⇋",
        "rightharpoonup" to "⇀", "leftharpoonup" to "↼", "hookrightarrow" to "↪", "hookleftarrow" to "↩",
        "rightleftarrows" to "⇄", "perp" to "⊥", "parallel" to "∥", "nparallel" to "∦", "mid" to "∣", "nmid" to "∤",
        "vdash" to "⊢", "dashv" to "⊣", "models" to "⊨", "asymp" to "≍", "doteq" to "≐", "prec" to "≺",
        "succ" to "≻", "preceq" to "⪯", "succeq" to "⪰", "leqslant" to "⩽", "geqslant" to "⩾", "lesssim" to "≲",
        "gtrsim" to "≳", "approxeq" to "≊", "coloneqq" to "≔", "eqqcolon" to "≕", "triangleq" to "≜",
        "nleq" to "≰", "ngeq" to "≱", "nless" to "≮", "ngtr" to "≯", "nsim" to "≁", "ncong" to "≇",
        "sqsubseteq" to "⊑", "sqsupseteq" to "⊒", "bowtie" to "⋈", "propto" to "∝", "varpropto" to "∝",
        "lessgtr" to "≶", "gtrless" to "≷", "leqq" to "≦", "geqq" to "≧", "eqsim" to "≂", "simeq" to "≃",
        "rightsquigarrow" to "⇝", "leadsto" to "⇝", "xrightarrow" to "⟶", "xleftarrow" to "⟵", "colon" to ":",
        "lt" to "<", "gt" to ">", "equal" to "=",
    )
    put(Atom.Open, "langle" to "⟨", "lfloor" to "⌊", "lceil" to "⌈", "lbrace" to "{", "lbrack" to "[", "lvert" to "|", "lVert" to "‖")
    put(Atom.Close, "rangle" to "⟩", "rfloor" to "⌋", "rceil" to "⌉", "rbrace" to "}", "rbrack" to "]", "rvert" to "|", "rVert" to "‖")
    put(Atom.Punct, "comma" to ",", "semicolon" to ";")
}

// ---------------------------------------------------------------- Layout

/** A typeset piece of math: its size around the baseline, and how to draw it at a baseline point. */
internal class MathBox(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val paint: DrawScope.(x: Float, y: Float, color: Color) -> Unit,
)

/** Display, text, script and scriptscript sizes, as in TeX. */
private val SCALE = floatArrayOf(1f, 1f, .7f, .5f)
private fun scriptLevel(level: Int) = if (level < 2) 2 else 3
private fun fracLevel(level: Int) = when (level) { 0 -> 1; 1 -> 2; else -> 3 }

internal class Typesetter(private val measurer: TextMeasurer, private val base: TextStyle, private val density: Density) {
    private val em = with(density) { (if (base.fontSize == TextUnit.Unspecified) 16.sp else base.fontSize).toPx() }
    private val cache = HashMap<String, TextLayoutResult>()

    fun layout(node: TexNode, level: Int): MathBox = when (node) {
        is Sym -> glyphBox(node.text, level, node.face)
        is Group -> row(node.items, level)
        is Space -> MathBox(node.em * size(level), 0f, 0f) { _, _, _ -> }
        is Scripts -> scripts(node, level)
        is Frac -> frac(node, level)
        is Root -> root(node, level)
        is BigOp -> bigOp(node, level)
        is Fenced -> fenced(node, level)
        is Grid -> grid(node, level)
        is Accent -> accent(node, level)
        is Stack -> stack(layout(node.base, level), node.over?.let { layout(it, scriptLevel(level)) },
            node.under?.let { layout(it, scriptLevel(level)) }, size(level))
    }

    private fun size(level: Int) = em * SCALE[level]
    private fun axis(level: Int) = .25f * size(level)
    private fun rule(level: Int) = max(1f, .055f * size(level))

    private fun measure(text: String, px: Float, face: MathFace): TextLayoutResult = cache.getOrPut("$face|$px|$text") {
        measurer.measure(
            text,
            base.copy(
                fontSize = with(density) { px.toSp() },
                fontStyle = if (face == MathFace.Italic || face == MathFace.BoldItalic) FontStyle.Italic else FontStyle.Normal,
                fontWeight = if (face == MathFace.Bold || face == MathFace.BoldItalic) FontWeight.Bold else FontWeight.Normal,
                letterSpacing = 0.sp, lineHeight = TextUnit.Unspecified, background = Color.Unspecified,
            ),
            softWrap = false, maxLines = 1,
        )
    }

    // Glyph boxes use the font's typical ink extents, not its line box, so stacked parts sit close as in print.
    private fun glyphBox(text: String, level: Int, face: MathFace, scale: Float = 1f, shift: Float = 0f): MathBox {
        val px = size(level) * scale
        val laid = measure(text, px, face)
        val italic = if (face == MathFace.Italic || face == MathFace.BoldItalic) .04f * px else 0f
        return MathBox(laid.size.width + italic, .72f * px - shift, .21f * px + shift) { x, y, color ->
            drawText(laid, color, Offset(x, y + shift - laid.firstBaseline))
        }
    }

    private fun Atom?.spacingTo(next: Atom?, script: Boolean): Float {
        if (this == null || next == null) return 0f
        val thin = 3 / 18f; val med = 4 / 18f; val thick = 5 / 18f
        fun ns(v: Float) = if (script) 0f else v
        return when (this) {
            Atom.Ord, Atom.Close -> when (next) { Atom.Op -> thin; Atom.Bin -> ns(med); Atom.Rel -> ns(thick); Atom.Inner -> ns(thin); else -> 0f }
            Atom.Op -> when (next) { Atom.Ord, Atom.Op -> thin; Atom.Rel -> ns(thick); Atom.Inner -> ns(thin); else -> 0f }
            Atom.Bin -> when (next) { Atom.Ord, Atom.Op, Atom.Open, Atom.Inner -> ns(med); else -> 0f }
            Atom.Rel -> when (next) { Atom.Ord, Atom.Op, Atom.Open, Atom.Inner -> ns(thick); else -> 0f }
            Atom.Punct -> when (next) { Atom.Close, Atom.Punct -> 0f; else -> ns(thin) }
            Atom.Inner -> when (next) { Atom.Op -> thin; Atom.Bin -> ns(med); Atom.Rel -> ns(thick); Atom.Close -> 0f; else -> ns(thin) }
            Atom.Open -> 0f
        }
    }

    private fun row(items: List<TexNode>, level: Int): MathBox {
        if (items.isEmpty()) return MathBox(0f, 0f, 0f) { _, _, _ -> }
        if (items.size == 1) return layout(items[0], level)
        val atoms = items.map { it.atom }.toMutableList()
        // A binary operator with nothing to combine on one side reads as a sign: "−x", "(+1)".
        val real = atoms.indices.filter { atoms[it] != null }
        real.forEachIndexed { k, index ->
            if (atoms[index] != Atom.Bin) return@forEachIndexed
            val prev = real.getOrNull(k - 1)?.let { atoms[it] }
            val next = real.getOrNull(k + 1)?.let { atoms[it] }
            if (prev == null || prev in LEFT_OF_SIGN || next == null || next in RIGHT_OF_SIGN) atoms[index] = Atom.Ord
        }
        val boxes = items.map { layout(it, level) }
        val xs = FloatArray(boxes.size)
        var x = 0f
        var prev: Atom? = null
        boxes.forEachIndexed { k, box ->
            val atom = atoms[k]
            if (atom != null) { x += prev.spacingTo(atom, level >= 2) * size(level); prev = atom }
            xs[k] = x
            x += box.width
        }
        return MathBox(max(x, 0f), boxes.maxOf { it.ascent }, boxes.maxOf { it.descent }) { ox, y, color ->
            boxes.forEachIndexed { k, box -> box.paint(this, ox + xs[k], y, color) }
        }
    }

    private fun scripts(node: Scripts, level: Int): MathBox {
        val s = size(level)
        val baseNode = node.base
        if (baseNode is BigOp && (baseNode.limits ?: (level == 0))) {
            return stack(layout(baseNode, level), node.sup?.let { layout(it, scriptLevel(level)) },
                node.sub?.let { layout(it, scriptLevel(level)) }, s)
        }
        val b = layout(baseNode, level)
        // A prime glyph already sits high: set it at full size beside the letter, not raised as a script (A′, f″).
        if (node.sub == null && (node.sup as? Sym)?.text?.all { it == '′' } == true) {
            val p = layout(node.sup, level)
            val gap = .03f * s
            return MathBox(b.width + gap + p.width, max(b.ascent, p.ascent), max(b.descent, p.descent)) { x, y, color ->
                b.paint(this, x, y, color)
                p.paint(this, x + b.width + gap, y, color)
            }
        }
        val sup = node.sup?.let { layout(it, scriptLevel(level)) }
        val sub = node.sub?.let { layout(it, scriptLevel(level)) }
        var u = max(b.ascent - .3f * s, .36f * s)
        var v = max(b.descent + .08f * s, if (sup == null) .18f * s else .26f * s)
        if (sup != null && sub != null) {
            val gap = (u - sup.descent) - (sub.ascent - v)
            if (gap < .12f * s) v += .12f * s - gap
        }
        if (sup != null) u = max(u, sup.descent + .2f * s)
        // A subscript tucks under a slanted letter; a superscript clears its overhang (X², f²).
        val slanted = baseNode is Sym && baseNode.face == MathFace.Italic
        val supX = b.width + (if (slanted) .07f else .02f) * s
        val subX = b.width - (if (slanted) .03f * s else 0f)
        val width = max(supX + (sup?.width ?: 0f), subX + (sub?.width ?: 0f)) + .04f * s
        val ascent = max(b.ascent, sup?.let { u + it.ascent } ?: 0f)
        val descent = max(b.descent, sub?.let { v + it.descent } ?: 0f)
        return MathBox(width, ascent, descent) { x, y, color ->
            b.paint(this, x, y, color)
            sup?.paint(this, x + supX, y - u, color)
            sub?.paint(this, x + subX, y + v, color)
        }
    }

    private fun stack(b: MathBox, over: MathBox?, under: MathBox?, s: Float): MathBox {
        val gap = .12f * s
        val width = maxOf(b.width, over?.width ?: 0f, under?.width ?: 0f)
        val ascent = b.ascent + (over?.let { gap + it.descent + it.ascent } ?: 0f)
        val descent = b.descent + (under?.let { gap + it.ascent + it.descent } ?: 0f)
        return MathBox(width, ascent, descent) { x, y, color ->
            b.paint(this, x + (width - b.width) / 2, y, color)
            over?.paint(this, x + (width - over.width) / 2, y - b.ascent - gap - over.descent, color)
            under?.paint(this, x + (width - under.width) / 2, y + b.descent + gap + under.ascent, color)
        }
    }

    private fun frac(node: Frac, level: Int): MathBox {
        val own = node.forceLevel ?: level
        val s = size(own)
        val inner = fracLevel(own)
        val num = layout(node.num, inner)
        val den = layout(node.den, inner)
        val t = if (node.rule) rule(own) else 0f
        val gap = (if (own == 0) .18f else .1f) * s
        val a = axis(own)
        val pad = .1f * s
        val width = max(num.width, den.width) + 2 * pad
        val numBaseline = a + t / 2 + gap + num.descent
        val denBaseline = -(a - t / 2 - gap - den.ascent)
        return MathBox(width, numBaseline + num.ascent, denBaseline + den.descent) { x, y, color ->
            num.paint(this, x + (width - num.width) / 2, y - numBaseline, color)
            den.paint(this, x + (width - den.width) / 2, y + denBaseline, color)
            if (t > 0f) drawLine(color, Offset(x + pad * .5f, y - a), Offset(x + width - pad * .5f, y - a), t)
        }
    }

    private fun root(node: Root, level: Int): MathBox {
        val s = size(level)
        val body = layout(node.body, level)
        val index = node.index?.let { layout(it, 3) }
        val t = rule(level)
        val gap = .14f * s
        val top = max(body.ascent, .62f * s) + gap + t
        val bottom = max(body.descent, .12f * s)
        val h = top + bottom
        val r = min(.5f * s + .08f * h, .9f * s)
        val lead = max(0f, (index?.width ?: 0f) - .45f * r)
        val width = lead + r + body.width + .12f * s
        val ascent = max(top, index?.let { h * .55f - bottom + it.descent + it.ascent + .05f * s } ?: 0f)
        return MathBox(width, ascent, bottom) { x, y, color ->
            val ox = x + lead
            val yb = y + bottom
            val yt = y - top + t / 2
            val path = Path().apply {
                moveTo(ox, yb - .46f * h)
                lineTo(ox + .2f * r, yb - .56f * h)
                lineTo(ox + .5f * r, yb - t / 2)
                lineTo(ox + r, yt)
                lineTo(ox + r + body.width + .12f * s, yt)
            }
            drawPath(path, color, style = Stroke(t, cap = StrokeCap.Round, join = StrokeJoin.Round))
            body.paint(this, ox + r + .06f * s, y, color)
            index?.paint(this, ox + .45f * r - index.width, yb - .56f * h - .05f * s - index.descent, color)
        }
    }

    private fun bigOp(node: BigOp, level: Int): MathBox {
        if (node.word) return glyphBox(node.symbol, level, MathFace.Roman)
        val integral = node.symbol in INTEGRALS
        val scale = if (level == 0) (if (integral) 1.9f else 2.1f) else (if (integral) 1.3f else 1.4f)
        val px = size(level) * scale
        // Centre the symbol on the math axis.
        val shift = (if (integral) .255f else .34f) * px - axis(level)
        val op = glyphBox(node.symbol, level, if (integral) MathFace.Italic else MathFace.Roman, scale, shift)
        val pad = .06f * size(level)
        return MathBox(op.width + 2 * pad, op.ascent, op.descent) { x, y, color -> op.paint(this, x + pad, y, color) }
    }

    private fun fenced(node: Fenced, level: Int): MathBox {
        val s = size(level)
        val body = layout(node.body, level)
        val a = axis(level)
        val half = max(max(body.ascent - a, body.descent + a) + .08f * s, .55f * s)
        val left = delimiter(node.left, a + half, half - a, s)
        val right = delimiter(node.right, a + half, half - a, s)
        return MathBox(left.width + body.width + right.width, max(body.ascent, a + half), max(body.descent, half - a)) { x, y, color ->
            left.paint(this, x, y, color)
            body.paint(this, x + left.width, y, color)
            right.paint(this, x + left.width + body.width, y, color)
        }
    }

    /** A delimiter drawn to any height: parentheses, brackets, braces, bars, angles, floors and ceilings. */
    private fun delimiter(d: String, top: Float, bottom: Float, s: Float): MathBox {
        if (d.isEmpty()) return MathBox(.06f * s, top, bottom) { _, _, _ -> }
        val h = top + bottom
        val stroke = max(1f, .065f * s)
        val width = when (d) { "|" -> .3f * s; "‖" -> .42f * s; else -> min(.3f * s + .07f * h, .62f * s) }
        if (d !in DRAWN) {
            val g = glyphBox(d, 1, MathFace.Roman)
            return MathBox(g.width, max(g.ascent, top), max(g.descent, bottom), g.paint)
        }
        return MathBox(width, top, bottom) { x, y, color ->
            val mirrored = d in ")]}⟩⌋⌉"
            fun px(f: Float) = if (mirrored) x + width - stroke - f * (width - 2 * stroke) else x + stroke + f * (width - 2 * stroke)
            val yt = y - top + stroke / 2
            val yb = y + bottom - stroke / 2
            val ym = (yt + yb) / 2
            val path = Path()
            when (d) {
                "(", ")" -> { path.moveTo(px(.9f), yt); path.cubicTo(px(0f), yt + .3f * h, px(0f), yb - .3f * h, px(.9f), yb) }
                "[", "]" -> { path.moveTo(px(.95f), yt); path.lineTo(px(.15f), yt); path.lineTo(px(.15f), yb); path.lineTo(px(.95f), yb) }
                "{", "}" -> {
                    val c = .12f * h
                    path.moveTo(px(1f), yt)
                    path.quadraticTo(px(.5f), yt, px(.5f), yt + c)
                    path.lineTo(px(.5f), ym - c)
                    path.quadraticTo(px(.5f), ym, px(0f), ym)
                    path.quadraticTo(px(.5f), ym, px(.5f), ym + c)
                    path.lineTo(px(.5f), yb - c)
                    path.quadraticTo(px(.5f), yb, px(1f), yb)
                }
                "⟨", "⟩" -> { path.moveTo(px(.9f), yt); path.lineTo(px(.1f), ym); path.lineTo(px(.9f), yb) }
                "⌊", "⌋" -> { path.moveTo(px(.2f), yt); path.lineTo(px(.2f), yb); path.lineTo(px(.95f), yb) }
                "⌈", "⌉" -> { path.moveTo(px(.95f), yt); path.lineTo(px(.2f), yt); path.lineTo(px(.2f), yb) }
                "|" -> { path.moveTo(x + width / 2, yt); path.lineTo(x + width / 2, yb) }
                "‖" -> {
                    path.moveTo(x + width * .32f, yt); path.lineTo(x + width * .32f, yb)
                    path.moveTo(x + width * .68f, yt); path.lineTo(x + width * .68f, yb)
                }
                "/" -> { path.moveTo(px(.9f), yt); path.lineTo(px(.1f), yb) }
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    private fun grid(node: Grid, level: Int): MathBox {
        val cellLevel = max(level, 1)
        val s = size(cellLevel)
        val cells = node.rows.map { row -> row.map { layout(it, cellLevel) } }
        val columns = cells.maxOfOrNull { it.size } ?: 0
        val colWidth = FloatArray(columns) { c -> cells.maxOf { it.getOrNull(c)?.width ?: 0f } }
        val rowAscent = cells.map { row -> max(row.maxOfOrNull { it.ascent } ?: 0f, .72f * s) }
        val rowDescent = cells.map { row -> max(row.maxOfOrNull { it.descent } ?: 0f, .21f * s) }
        val rowGap = (if (node.align == GridAlign.Left) .3f else .4f) * s
        fun gapBefore(c: Int) = when {
            c == 0 -> 0f
            node.align == GridAlign.Aligned -> if (c % 2 == 1) 0f else 1.2f * s
            else -> s
        }
        val colX = FloatArray(columns)
        var x = 0f
        for (c in 0 until columns) { x += gapBefore(c); colX[c] = x; x += colWidth[c] }
        val inner = x
        val total = rowAscent.sum() + rowDescent.sum() + rowGap * (cells.size - 1).coerceAtLeast(0)
        val a = axis(level)
        val top = a + total / 2
        val bottom = total / 2 - a
        val left = delimiter(node.left, top + .06f * s, bottom + .06f * s, s)
        val right = delimiter(node.right, top + .06f * s, bottom + .06f * s, s)
        val pad = if (node.left.isEmpty() && node.right.isEmpty()) 0f else .12f * s
        return MathBox(left.width + pad + inner + pad + right.width, top + .06f * s, bottom + .06f * s) { ox, y, color ->
            left.paint(this, ox, y, color)
            var rowTop = y - top
            cells.forEachIndexed { r, row ->
                val baseline = rowTop + rowAscent[r]
                row.forEachIndexed { c, cell ->
                    val slack = colWidth[c] - cell.width
                    val dx = when {
                        node.align == GridAlign.Left -> 0f
                        node.align == GridAlign.Aligned -> if (c % 2 == 0) slack else 0f
                        else -> slack / 2
                    }
                    cell.paint(this, ox + left.width + pad + colX[c] + dx, baseline, color)
                }
                rowTop = baseline + rowDescent[r] + rowGap
            }
            right.paint(this, ox + left.width + pad + inner + pad, y, color)
        }
    }

    private fun accent(node: Accent, level: Int): MathBox {
        val s = size(level)
        val body = layout(node.body, level)
        val t = rule(level)
        if (node.kind == AccentKind.Under) {
            return MathBox(body.width, body.ascent, body.descent + .16f * s) { x, y, color ->
                body.paint(this, x, y, color)
                drawLine(color, Offset(x, y + body.descent + .08f * s), Offset(x + body.width, y + body.descent + .08f * s), t)
            }
        }
        val lift = .24f * s
        val slant = if (node.body is Sym && node.body.face == MathFace.Italic) .06f * s else 0f
        return MathBox(body.width, body.ascent + lift, body.descent) { x, y, color ->
            body.paint(this, x, y, color)
            val base = y - body.ascent - .08f * s
            val cx = x + body.width / 2 + slant
            val stroke = Stroke(t, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = when (node.kind) { AccentKind.Bar, AccentKind.Vec -> body.width; else -> min(max(body.width * .8f, .36f * s), 1.2f * s) }
            when (node.kind) {
                AccentKind.Bar -> drawLine(color, Offset(x + .04f * s, base - .06f * s), Offset(x + body.width - .02f * s, base - .06f * s), t)
                AccentKind.Vec -> {
                    val yv = base - .07f * s
                    val end = x + max(body.width, .4f * s)
                    drawLine(color, Offset(x + .04f * s + slant, yv), Offset(end + slant, yv), t)
                    drawPath(Path().apply {
                        moveTo(end + slant - .14f * s, yv - .09f * s); lineTo(end + slant, yv); lineTo(end + slant - .14f * s, yv + .09f * s)
                    }, color, style = stroke)
                }
                AccentKind.Hat, AccentKind.Check -> {
                    val up = if (node.kind == AccentKind.Hat) -1f else 1f
                    val mid = base - .08f * s + up * .08f * s
                    drawPath(Path().apply {
                        moveTo(cx - w / 2, base - .08f * s - up * .04f * s); lineTo(cx, mid - up * .04f * s); lineTo(cx + w / 2, base - .08f * s - up * .04f * s)
                    }, color, style = stroke)
                }
                AccentKind.Tilde -> drawPath(Path().apply {
                    val yy = base - .08f * s
                    moveTo(cx - w / 2, yy + .03f * s)
                    cubicTo(cx - w / 4, yy - .12f * s, cx + w / 4, yy + .12f * s, cx + w / 2, yy - .03f * s)
                }, color, style = stroke)
                AccentKind.Dot -> drawCircle(color, .055f * s, Offset(cx, base - .06f * s))
                AccentKind.DDot -> {
                    drawCircle(color, .055f * s, Offset(cx - .12f * s, base - .06f * s))
                    drawCircle(color, .055f * s, Offset(cx + .12f * s, base - .06f * s))
                }
                AccentKind.Under -> Unit
            }
        }
    }

    /** Math axis height for the outermost level: where fraction bars and operators are centred. */
    fun axisOf(level: Int) = axis(level)
}

private val LEFT_OF_SIGN = setOf(Atom.Bin, Atom.Op, Atom.Rel, Atom.Open, Atom.Punct)
private val RIGHT_OF_SIGN = setOf(Atom.Rel, Atom.Close, Atom.Punct)
private const val DRAWN = "()[]{}⟨⟩⌊⌋⌈⌉|‖/"
