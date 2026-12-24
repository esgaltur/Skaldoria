package com.skaldoria.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.theme.PresentationTheme

/**
 * Visual mathematical formula and LaTeX equation renderer in Compose Desktop.
 * Renders publishing-quality mathematical formulas with proper fractions, Greek symbols,
 * superscripts, subscripts, and operators.
 *
 * Supports both block/display equation mode ([isBlock] = true) with card chrome and LaTeX toggle,
 * and compact inline equation mode ([isBlock] = false).
 */
@Composable
fun MathFormulaRenderer(
    formula: String,
    theme: PresentationTheme,
    isBlock: Boolean = true,
    modifier: Modifier = Modifier
) {
    var showRawLatex by remember { mutableStateOf(false) }
    val cleanedFormula = remember(formula) { formula.trim().removeSurrounding("$$").removeSurrounding("$").trim() }

    if (isBlock) {
        // ADR-002: Block display formulas use the shared DiagramCard chrome
        DiagramCard(
            title = "MATHEMATICAL SPECIFICATION",
            icon = Icons.Default.Calculate,
            iconDescription = "Math Equation",
            theme = theme,
            modifier = modifier,
            trailing = {
                IconButton(
                    onClick = { showRawLatex = !showRawLatex },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = "Toggle Raw LaTeX",
                        tint = if (showRawLatex) theme.primary else theme.textMuted
                    )
                }
            }
        ) {
            if (showRawLatex) {
                // Theme-adaptive Raw LaTeX Code Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (theme.isDark) theme.codeBackground else theme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(20.dp)
                ) {
                    Text(
                        text = cleanedFormula,
                        color = if (theme.isDark) theme.codeText else theme.textPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    )
                }
            } else {
                // Rendered High-Fidelity Mathematical Formula Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp, horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    RenderLatexExpression(cleanedFormula, theme, isBlock = true)
                }
            }
        }
    } else {
        // Compact inline math badge
        Surface(
            modifier = modifier,
            color = if (theme.isDark) theme.surface.copy(alpha = 0.85f) else theme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(6.dp)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                RenderLatexExpression(cleanedFormula, theme, isBlock = false)
            }
        }
    }
}

/**
 * Decomposes LaTeX formula into formatted UI components (fractions, roots, superscripts, subscripts).
 */
@Composable
private fun RenderLatexExpression(
    rawFormula: String,
    theme: PresentationTheme,
    isBlock: Boolean = true
) {
    val fracInfo = findFraction(rawFormula)
    val baseSize = if (isBlock) 28 else 18
    val linearSize = if (isBlock) 32 else 20
    val numDenSize = if (isBlock) 22 else 14
    val parenSize = if (isBlock) 44.sp else 24.sp

    if (fracInfo != null) {
        val before = rawFormula.substring(0, fracInfo.startIndex).trim()
        val num = fracInfo.numerator
        val den = fracInfo.denominator
        val after = rawFormula.substring(fracInfo.endIndex).trim()

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isBlock) 6.dp else 4.dp)
        ) {
            if (before.isNotBlank()) {
                LatexTextSegment(before, theme, fontSize = baseSize)
            }

            if (fracInfo.isEnclosedInParens) {
                Text(
                    text = "(",
                    fontSize = parenSize,
                    fontWeight = FontWeight.Light,
                    fontFamily = FontFamily.Serif,
                    color = theme.textSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            // Fraction vertical stack
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                LatexTextSegment(num, theme, fontSize = numDenSize)
                Spacer(Modifier.height(if (isBlock) 3.dp else 2.dp))
                Box(
                    modifier = Modifier
                        .width(fractionBarLength(num, den).times(if (isBlock) 14 else 9).coerceAtLeast(if (isBlock) 36 else 22).dp)
                        .height(if (isBlock) 2.5.dp else 1.5.dp)
                        .background(theme.primary)
                )
                Spacer(Modifier.height(if (isBlock) 3.dp else 2.dp))
                LatexTextSegment(den, theme, fontSize = numDenSize)
            }

            if (fracInfo.isEnclosedInParens) {
                Text(
                    text = ")",
                    fontSize = parenSize,
                    fontWeight = FontWeight.Light,
                    fontFamily = FontFamily.Serif,
                    color = theme.textSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            if (after.isNotBlank()) {
                LatexTextSegment(after, theme, fontSize = baseSize)
            }
        }
    } else {
        // Linear Math Expression with formatting
        LatexTextSegment(rawFormula, theme, fontSize = linearSize)
    }
}

private fun fractionBarLength(numerator: String, denominator: String): Int = maxOf(
    LatexSymbolMapper.preprocessDelimitersAndSymbols(numerator).length,
    LatexSymbolMapper.preprocessDelimitersAndSymbols(denominator).length
)

data class FractionInfo(
    val startIndex: Int,
    val endIndex: Int,
    val numerator: String,
    val denominator: String,
    val isEnclosedInParens: Boolean
)

fun findFraction(text: String): FractionInfo? {
    val fracIdx = text.indexOf("\\frac")
    if (fracIdx == -1) return null

    var startIdx = fracIdx
    var isEnclosed = false

    // Check if preceded by \left( or (
    val prefix = text.substring(0, fracIdx).trimEnd()
    if (prefix.endsWith("\\left(")) {
        startIdx = text.lastIndexOf("\\left(", fracIdx)
        isEnclosed = true
    } else if (prefix.endsWith("(")) {
        startIdx = text.lastIndexOf("(", fracIdx)
        isEnclosed = true
    }

    // Find numerator: { ... }
    val firstBrace = text.indexOf('{', fracIdx + 5)
    if (firstBrace == -1) return null
    val numCloseBrace = findMatchingBrace(text, firstBrace) ?: return null
    val num = text.substring(firstBrace + 1, numCloseBrace).trim()

    // Find denominator: { ... }
    val secondBrace = text.indexOf('{', numCloseBrace + 1)
    if (secondBrace == -1 || text.substring(numCloseBrace + 1, secondBrace).isNotBlank()) return null
    val denCloseBrace = findMatchingBrace(text, secondBrace) ?: return null
    val den = text.substring(secondBrace + 1, denCloseBrace).trim()

    var endIdx = denCloseBrace + 1
    if (isEnclosed) {
        val suffix = text.substring(endIdx).trimStart()
        if (suffix.startsWith("\\right)")) {
            val rightIdx = text.indexOf("\\right)", endIdx)
            endIdx = rightIdx + 7
        } else if (suffix.startsWith(")")) {
            val parenIdx = text.indexOf(")", endIdx)
            endIdx = parenIdx + 1
        }
    }

    return FractionInfo(startIdx, endIdx, num, den, isEnclosed)
}

fun findMatchingBrace(text: String, openBraceIndex: Int): Int? {
    var depth = 0
    for (i in openBraceIndex until text.length) {
        if (text[i] == '{') depth++
        else if (text[i] == '}') {
            depth--
            if (depth == 0) return i
        }
    }
    return null
}

@Composable
private fun LatexTextSegment(
    text: String,
    theme: PresentationTheme,
    fontSize: Int = 28
) {
    val annotated = buildLatexAnnotatedString(text, theme, fontSize)

    Text(
        text = annotated,
        letterSpacing = 0.5.sp
    )
}

/**
 * Builds an AnnotatedString from a LaTeX string, converting Greek letters,
 * delimiters, subscripts (_x or _{sub}), and superscripts (^x or ^{sup}).
 */
fun buildLatexAnnotatedString(
    raw: String,
    theme: PresentationTheme,
    baseFontSize: Int
): AnnotatedString = buildAnnotatedString {
    for (segment in LatexTextCommandParser.split(LatexTextCommandParser.unwrapScriptedText(applyMathStyleCommands(raw)))) {
        if (segment.isText) {
            appendUprightText(segment.content, theme, baseFontSize)
        } else {
            appendMathRun(LatexSymbolMapper.preprocessDelimitersAndSymbols(segment.content), theme, baseFontSize)
        }
    }
}

/** Upright (roman) text, as produced by `\text{...}` and friends. */
private fun AnnotatedString.Builder.appendUprightText(text: String, theme: PresentationTheme, baseFontSize: Int) {
    withStyle(
        SpanStyle(
            fontSize = baseFontSize.sp,
            fontWeight = FontWeight.Normal,
            fontStyle = FontStyle.Normal,
            fontFamily = FontFamily.Serif,
            color = theme.primary
        )
    ) {
        append(text)
    }
}

private fun AnnotatedString.Builder.appendMathRun(cleaned: String, theme: PresentationTheme, baseFontSize: Int) {
    var i = 0
    while (i < cleaned.length) {
        val c = cleaned[i]

        // Subscript: _{...} or _char
        if (c == '_') {
            i++
            if (i < cleaned.length && cleaned[i] == '{') {
                val endBrace = cleaned.indexOf('}', i + 1)
                if (endBrace != -1) {
                    val subText = cleaned.substring(i + 1, endBrace)
                    withStyle(
                        SpanStyle(
                            fontSize = (baseFontSize * 0.62).sp,
                            baselineShift = BaselineShift.Subscript,
                            fontStyle = FontStyle.Italic,
                            fontFamily = FontFamily.Serif,
                            color = theme.textSecondary
                        )
                    ) {
                        append(subText)
                    }
                    i = endBrace + 1
                    continue
                }
            } else if (i < cleaned.length) {
                val subChar = cleaned[i].toString()
                withStyle(
                    SpanStyle(
                        fontSize = (baseFontSize * 0.62).sp,
                        baselineShift = BaselineShift.Subscript,
                        fontStyle = FontStyle.Italic,
                        fontFamily = FontFamily.Serif,
                        color = theme.textSecondary
                    )
                ) {
                    append(subChar)
                }
                i++
                continue
            }
        }

        // Superscript: ^{...} or ^char
        if (c == '^') {
            i++
            if (i < cleaned.length && cleaned[i] == '{') {
                val endBrace = cleaned.indexOf('}', i + 1)
                if (endBrace != -1) {
                    val supText = cleaned.substring(i + 1, endBrace)
                    withStyle(
                        SpanStyle(
                            fontSize = (baseFontSize * 0.62).sp,
                            baselineShift = BaselineShift.Superscript,
                            fontStyle = FontStyle.Italic,
                            fontFamily = FontFamily.Serif,
                            color = theme.textSecondary
                        )
                    ) {
                        append(supText)
                    }
                    i = endBrace + 1
                    continue
                }
            } else if (i < cleaned.length) {
                val supChar = cleaned[i].toString()
                withStyle(
                    SpanStyle(
                        fontSize = (baseFontSize * 0.62).sp,
                        baselineShift = BaselineShift.Superscript,
                        fontStyle = FontStyle.Italic,
                        fontFamily = FontFamily.Serif,
                        color = theme.textSecondary
                    )
                ) {
                    append(supChar)
                }
                i++
                continue
            }
        }

        // Mathematical Operators and Parentheses
        if (c in setOf('=', '+', '-', '·', '×', '÷', '±', '∓', '≈', '≠', '≤', '≥', '(', ')', '[', ']', '{', '}', '|')) {
            withStyle(
                SpanStyle(
                    fontSize = baseFontSize.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = FontFamily.Serif,
                    color = theme.textPrimary
                )
            ) {
                append(c)
            }
            i++
            continue
        }

        // Variables and Greek Letters
        withStyle(
            SpanStyle(
                fontSize = baseFontSize.sp,
                fontWeight = FontWeight.SemiBold,
                fontStyle = if (c.isLetter()) FontStyle.Italic else FontStyle.Normal,
                fontFamily = FontFamily.Serif,
                color = if (c.isLetter() || c in "αβγδεζηθικλμνξπρστυφχψωΓΔΘΛΞΠΣΦΨΩ") theme.primary else theme.textPrimary
            )
        ) {
            append(c)
        }
        i++
    }
}

/**
 * Splits a formula into math runs and the plain-text contents of `\text{...}`-style commands,
 * which LaTeX typesets upright and verbatim rather than as italic math symbols.
 */
object LatexTextCommandParser {
    data class Segment(val content: String, val isText: Boolean)

    // Longest names first so "\textrm" is not consumed as "\text".
    private val TEXT_COMMANDS = listOf(
        "\\operatorname", "\\textrm", "\\textit", "\\textbf", "\\mathrm", "\\mathbf", "\\mathit", "\\text", "\\mbox"
    )

    fun split(input: String): List<Segment> {
        val segments = mutableListOf<Segment>()
        val math = StringBuilder()

        fun flushMath() {
            if (math.isNotEmpty()) segments += Segment(math.toString(), isText = false)
            math.clear()
        }

        var i = 0
        while (i < input.length) {
            val command = commandAt(input, i)
            val closeBrace = command?.let { findMatchingBrace(input, i + it.length) }
            if (command != null && closeBrace != null) {
                flushMath()
                segments += Segment(input.substring(i + command.length + 1, closeBrace), isText = true)
                i = closeBrace + 1
            } else {
                math.append(input[i++])
            }
        }
        flushMath()
        return segments
    }

    fun stripCommands(input: String): String = split(input).joinToString("") { it.content }

    private val SCRIPTED_TEXT = Regex("""([_^])\{\s*\\(?:text|textrm|mathrm|mbox)\{([^{}]*)\}\s*\}""")

    /**
     * Unwraps `_{\text{x}}` / `^{\text{x}}` to `_{x}` / `^{x}`. Otherwise [split] lifts the
     * `\text` out of the script braces and leaves a dangling `_{` … `}` behind.
     */
    fun unwrapScriptedText(input: String): String = SCRIPTED_TEXT.replace(input, "$1{$2}")

    private fun commandAt(input: String, index: Int): String? =
        TEXT_COMMANDS.firstOrNull { input.startsWith(it, index) && input.startsWith("{", index + it.length) }
}

/**
 * Maps LaTeX symbol commands to Unicode mathematical characters and cleans delimiters.
 */
object LatexSymbolMapper {
    private val SYMBOLS = mapOf(
        // Delimiters & Groupings
        "\\left(" to "(",
        "\\right)" to ")",
        "\\left[" to "[",
        "\\right]" to "]",
        "\\left\\{" to "{",
        "\\right\\}" to "}",
        "\\left|" to "|",
        "\\right|" to "|",
        "\\left." to "",
        "\\right." to "",

        // Greek letters
        "\\alpha" to "α",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\epsilon" to "ε",
        "\\zeta" to "ζ",
        "\\eta" to "η",
        "\\theta" to "θ",
        "\\iota" to "ι",
        "\\kappa" to "κ",
        "\\lambda" to "λ",
        "\\mu" to "μ",
        "\\nu" to "ν",
        "\\xi" to "ξ",
        "\\pi" to "π",
        "\\rho" to "ρ",
        "\\sigma" to "σ",
        "\\tau" to "τ",
        "\\upsilon" to "υ",
        "\\phi" to "φ",
        "\\chi" to "χ",
        "\\psi" to "ψ",
        "\\omega" to "ω",
        "\\Gamma" to "Γ",
        "\\Delta" to "Δ",
        "\\Theta" to "Θ",
        "\\Lambda" to "Λ",
        "\\Xi" to "Ξ",
        "\\Pi" to "Π",
        "\\Sigma" to "Σ",
        "\\Phi" to "Φ",
        "\\Psi" to "Ψ",
        "\\Omega" to "Ω",

        // Operators & Relations
        "\\times" to " × ",
        "\\cdot" to " · ",
        "\\div" to " ÷ ",
        "\\pm" to " ± ",
        "\\mp" to " ∓ ",
        "\\approx" to " ≈ ",
        "\\neq" to " ≠ ",
        "\\leq" to " ≤ ",
        "\\geq" to " ≥ ",
        "\\ll" to " ≪ ",
        "\\gg" to " ≫ ",
        "\\equiv" to " ≡ ",
        "\\sim" to " ∼ ",
        "\\propto" to " ∝ ",
        "\\infty" to "∞",
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\neg" to "¬",
        "\\in" to " ∈ ",
        "\\notin" to " ∉ ",
        "\\subset" to " ⊂ ",
        "\\subseteq" to " ⊆ ",
        "\\cup" to " ∪ ",
        "\\cap" to " ∩ ",
        "\\rightarrow" to " → ",
        "\\to" to " → ",
        "\\Rightarrow" to " ⇒ ",
        "\\leftrightarrow" to " ↔ ",
        "\\Leftrightarrow" to " ⇔ ",
        "\\leftarrow" to " ← ",
        "\\Leftarrow" to " ⇐ ",

        // Calculus & Functions
        "\\int" to "∫",
        "\\iint" to "∬",
        "\\oint" to "∮",
        "\\sum" to "∑",
        "\\prod" to "∏",

        // Norms & absolute-value bars
        "\\|" to "‖",
        "\\lVert" to "‖",
        "\\rVert" to "‖",
        "\\Vert" to "‖",
        "\\vert" to "|",
        "\\lvert" to "|",
        "\\rvert" to "|",
        "\\lim" to "lim",
        "\\sin" to "sin",
        "\\cos" to "cos",
        "\\tan" to "tan",
        "\\log" to "log",
        "\\ln" to "ln",
        "\\exp" to "exp",
        "\\sqrt" to "√",

        // Short relation aliases
        "\\le" to " ≤ ",
        "\\ge" to " ≥ ",
        "\\ne" to " ≠ ",
        "\\ldots" to "…",
        "\\cdots" to "⋯",

        // Spacing — LaTeX layout hints, rendered as plain gaps
        "\\qquad" to "    ",
        "\\quad" to "  ",
        "\\ " to " ",
        "\\," to " ",
        "\\;" to " ",
        "\\:" to " ",
        "\\!" to "",

        // Delimiter sizing — the delimiter that follows is kept, the size hint is dropped
        "\\bigl" to "",
        "\\bigr" to "",
        "\\Bigl" to "",
        "\\Bigr" to "",
        "\\big" to "",
        "\\Big" to "",
        "\\bigg" to "",
        "\\Bigg" to ""
    )

    /**
     * One pass over the input, longest command first, so a command never eats the prefix of a
     * longer one (`\in` inside `\int`, `\le` inside `\left`). A command ending in a letter only
     * matches when no letter follows, the way TeX tokenises control words.
     */
    private val SYMBOL_PATTERN = Regex(
        SYMBOLS.keys.sortedByDescending { it.length }.joinToString("|") { command ->
            Regex.escape(command) + if (command.last().isLetter()) "(?![A-Za-z])" else ""
        }
    )

    fun preprocessDelimitersAndSymbols(input: String): String =
        SYMBOL_PATTERN.replace(LatexTextCommandParser.stripCommands(input)) { SYMBOLS.getValue(it.value) }
}

/**
 * Rewrites `\mathcal{...}` and `\mathbb{...}` to their Unicode script / double-struck letters
 * before the rest of the formula is parsed, so `\mathcal{L}` reads as ℒ rather than as the raw
 * command. Capitals are mapped (the common case); other characters pass through unchanged.
 */
private fun applyMathStyleCommands(raw: String): String =
    MATH_STYLE_COMMAND.replace(raw) { match ->
        val table = if (match.groupValues[1] == "mathcal") SCRIPT_CAPITALS else BLACKBOARD_CAPITALS
        match.groupValues[2].map { ch -> table[ch.uppercase()] ?: ch.toString() }.joinToString("")
    }

private val MATH_STYLE_COMMAND = Regex("""\\(mathcal|mathbb)\{([^{}]*)\}""")

private val SCRIPT_CAPITALS = mapOf(
    "A" to "𝒜", "B" to "ℬ", "C" to "𝒞", "D" to "𝒟", "E" to "ℰ", "F" to "ℱ", "G" to "𝒢",
    "H" to "ℋ", "I" to "ℐ", "J" to "𝒥", "K" to "𝒦", "L" to "ℒ", "M" to "ℳ", "N" to "𝒩",
    "O" to "𝒪", "P" to "𝒫", "Q" to "𝒬", "R" to "ℛ", "S" to "𝒮", "T" to "𝒯", "U" to "𝒰",
    "V" to "𝒱", "W" to "𝒲", "X" to "𝒳", "Y" to "𝒴", "Z" to "𝒵"
)

private val BLACKBOARD_CAPITALS = mapOf(
    "A" to "𝔸", "B" to "𝔹", "C" to "ℂ", "D" to "𝔻", "E" to "𝔼", "F" to "𝔽", "G" to "𝔾",
    "H" to "ℍ", "I" to "𝕀", "J" to "𝕁", "K" to "𝕂", "L" to "𝕃", "M" to "𝕄", "N" to "ℕ",
    "O" to "𝕆", "P" to "ℙ", "Q" to "ℚ", "R" to "ℝ", "S" to "𝕊", "T" to "𝕋", "U" to "𝕌",
    "V" to "𝕍", "W" to "𝕎", "X" to "𝕏", "Y" to "𝕐", "Z" to "ℤ"
)
