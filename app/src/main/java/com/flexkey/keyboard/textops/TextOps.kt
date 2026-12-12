package com.flexkey.keyboard.textops

/** What the service should do for a key. Pure Kotlin: no android.* imports. */
sealed interface Edit {
    /** Replace the selection / insert [text] and put the cursor after it. */
    data class Replace(val text: String) : Edit
    /** Move the cursor one character right (typed a close char that is already there). */
    data object SkipOver : Edit
    /** Delete the char before and the char after the cursor. */
    data object DeletePair : Edit
    /** Commit [text] with the cursor after it, then [trailing] with the cursor kept before it. */
    data class Insert(val text: String, val trailing: String = "") : Edit
    /** Delete [count] chars before the cursor. */
    data class DeleteBefore(val count: Int) : Edit
    /** No special rule applies: do the normal thing. */
    data object None : Edit
}

object TextOps {
    private val pairs = mapOf('(' to ')', '[' to ']', '{' to '}')

    /** FR-21: with a selection, a pair key wraps it: `abc` -> `[abc]`. */
    fun wrap(open: Char, close: Char, selected: String?): Edit =
        if (selected.isNullOrEmpty()) Edit.None else Edit.Replace("$open$selected$close")

    /** FR-22: typing a close char when the next char is that same close char moves past it. */
    fun typeChar(c: Char, after: String?): Edit =
        if (c in pairs.values && after?.firstOrNull() == c) Edit.SkipOver else Edit.None

    private const val OPENERS = "{([:"
    const val DEFAULT_INDENT = "  "

    private fun isIndentChar(c: Char) = c == ' ' || c == '\t'

    /**
     * FR-24: Enter copies the current line's leading whitespace and adds one [indentUnit]
     * after a line ending in `{ ( [ :`. Between a bracket pair `{|}` it opens a block with the
     * close char on its own line. [textBefore]/[textAfter] are the text around the cursor.
     * Returns [Edit.None] when a plain Enter is right (no indent, or the app gave no text).
     */
    fun enter(textBefore: String?, textAfter: String?, indentUnit: String = DEFAULT_INDENT): Edit {
        val line = (textBefore ?: return Edit.None).substringAfterLast('\n')
        val indent = line.takeWhile(::isIndentChar)
        val last = line.trimEnd().lastOrNull()
        if (last == null || last !in OPENERS) {
            return if (indent.isEmpty()) Edit.None else Edit.Insert("\n$indent")
        }
        val inner = indent + indentUnit
        val splitsPair = pairs[last] != null && textAfter?.firstOrNull() == pairs[last]
        return if (splitsPair) Edit.Insert("\n$inner", "\n$indent") else Edit.Insert("\n$inner")
    }

    /**
     * FR-25: backspace inside leading whitespace removes one indent level (back to the previous
     * multiple of [indentUnit]); a tab counts as one level. Only when the cursor is in the indent.
     */
    fun smartBackspace(textBefore: String?, selected: String?, indentUnit: String = DEFAULT_INDENT): Edit {
        if (!selected.isNullOrEmpty()) return Edit.None
        val line = (textBefore ?: return Edit.None).substringAfterLast('\n')
        if (line.isEmpty() || !line.all(::isIndentChar)) return Edit.None
        if (line.last() == '\t') return Edit.DeleteBefore(1)
        val spaces = line.takeLastWhile { it == ' ' }.length
        val rem = spaces % indentUnit.length
        return Edit.DeleteBefore(if (rem == 0) indentUnit.length else rem)
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    /**
     * Swipe-delete: how many chars before the cursor to remove for [words] words. A word is a run
     * of word chars or of punctuation, with the spaces after it. Never crosses a newline except
     * that a newline right before the cursor counts as one word step.
     */
    fun wordsBackLength(textBefore: String?, words: Int): Int {
        val s = textBefore ?: return 0
        var i = s.length
        for (n in 0 until words) {
            if (i == 0) break
            if (s[i - 1] == '\n') { i--; continue }
            while (i > 0 && isIndentChar(s[i - 1])) i--
            if (i > 0 && s[i - 1] != '\n') {
                val word = isWordChar(s[i - 1])
                while (i > 0 && s[i - 1] != '\n' && !isIndentChar(s[i - 1]) && isWordChar(s[i - 1]) == word) i--
            }
        }
        return s.length - i
    }

    /** Swipe-delete: chars back to the start of the line (just the newline if already at line start). */
    fun lineBackLength(textBefore: String?): Int {
        val s = textBefore?.takeIf { it.isNotEmpty() } ?: return 0
        val line = s.length - 1 - s.lastIndexOf('\n')
        return if (line == 0) 1 else line
    }

    // --- FR-30: select word / line, duplicate line. Spans are (chars back, chars forward) from the cursor. ---

    /** The word (letters, digits, `_`) touching the cursor, or null if there is none. */
    fun wordSpan(before: String?, after: String?): Pair<Int, Int>? {
        val back = before.orEmpty().takeLastWhile(::isWordChar).length
        val forward = after.orEmpty().takeWhile(::isWordChar).length
        return if (back + forward == 0) null else back to forward
    }

    /** The current line (without its newline). Both counts 0 means an empty line. */
    fun lineSpan(before: String?, after: String?): Pair<Int, Int> =
        before.orEmpty().substringAfterLast('\n').length to after.orEmpty().substringBefore('\n').length

    // --- FR-31: case conversion ---

    enum class CaseStyle { CAMEL, SNAKE, KEBAB, UPPER }

    /** Splits an identifier or phrase into lowercase words (separators, camelCase and ACRONYMWord boundaries). */
    fun splitWords(text: String): List<String> {
        val words = mutableListOf<String>()
        val cur = StringBuilder()
        fun flush() {
            if (cur.isNotEmpty()) words += cur.toString().lowercase()
            cur.clear()
        }
        for ((i, c) in text.withIndex()) {
            if (!c.isLetterOrDigit()) { flush(); continue }
            if (c.isUpperCase() && cur.isNotEmpty()) {
                val prev = text[i - 1]
                val nextLower = i + 1 < text.length && text[i + 1].isLowerCase()
                if (prev.isLowerCase() || prev.isDigit() || (prev.isUpperCase() && nextLower)) flush()
            }
            cur.append(c)
        }
        flush()
        return words
    }

    /** `user_name` -> `userName`, `userName` -> `user_name` / `user-name` / `USER_NAME`. Edge whitespace is kept. */
    fun convertCase(text: String, style: CaseStyle): String {
        val words = splitWords(text)
        if (words.isEmpty()) return text
        val lead = text.takeWhile { it.isWhitespace() }
        val trail = text.takeLastWhile { it.isWhitespace() }
        val body = when (style) {
            CaseStyle.CAMEL -> words.first() + words.drop(1).joinToString("") { w -> w.replaceFirstChar { it.uppercase() } }
            CaseStyle.SNAKE -> words.joinToString("_")
            CaseStyle.KEBAB -> words.joinToString("-")
            CaseStyle.UPPER -> words.joinToString("_").uppercase()
        }
        return lead + body + trail
    }

    /** FR-23: backspace between an empty pair `(|)` deletes both. */
    fun backspace(before: String?, after: String?, selected: String?): Edit {
        if (!selected.isNullOrEmpty()) return Edit.None
        val open = before?.lastOrNull() ?: return Edit.None
        val close = after?.firstOrNull() ?: return Edit.None
        return if (pairs[open] == close) Edit.DeletePair else Edit.None
    }
}
