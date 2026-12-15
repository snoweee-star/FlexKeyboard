package com.flexkey.keyboard.profile

import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout

/**
 * Layout presets (spec §10, FR-46): the user's main layout plus one extra row of keys, so the user's own
 * edits to the main layout carry over to every preset. Pure Kotlin.
 */
object Presets {
    const val MAIN = "main"

    /** What the top bar's layout switcher cycles through, in order. */
    val names = listOf(MAIN, "dev", "terminal", "vim", "markdown")

    private val terminalRow = listOf(
        Key("|"), Key("~"), Key("$"),
        Key("←", action = "key.left"), Key("↓", action = "key.down"),
        Key("↑", action = "key.up"), Key("→", action = "key.right"),
        Key("home", action = "key.home"), Key("end", action = "key.end"),
    )

    /** The extra row of a preset, or null for [MAIN] and unknown names. */
    fun extraRow(name: String): List<Key>? = when (name) {
        // The symbols the main layout only has behind hold-popups, always visible.
        "dev" -> listOf(";", "'", "?", "@", "&", "|", "\\", "^", "~", "$", "`").map { Key(it) }
        "terminal" -> terminalRow
        "vim" -> listOf(
            Key("esc"), Key(":w", text = ":w"), Key(":q", text = ":q"), Key(":wq", text = ":wq"),
            Key("dd", text = "dd"), Key("yy", text = "yy"), Key("gg", text = "gg"), Key("G", text = "G"),
        )
        "markdown" -> listOf(
            Key("#", text = "# "), Key("##", text = "## "), Key("###", text = "### "), Key("-", text = "- "),
            Key("1.", text = "1. "), Key(">", text = "> "), Key("[ ]", text = "- [ ] "), Key("```", text = "```"),
        )
        else -> null
    }

    /** [base] with the preset's extra row appended (unchanged for main / unknown names). */
    fun apply(base: Layout, name: String): Layout =
        extraRow(name)?.let { base.copy(rows = base.rows + listOf(it)) } ?: base

    /** The preset after [name] in the cycle (wraps around; unknown names go to the first preset after main). */
    fun next(name: String): String = names[(names.indexOf(name) + 1) % names.size]
}
