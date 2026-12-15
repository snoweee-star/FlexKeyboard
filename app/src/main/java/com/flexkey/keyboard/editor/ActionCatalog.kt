package com.flexkey.keyboard.editor

/** An action a key (or popup item) can run. [id] is what the layout JSON stores in `"action"`. */
data class ActionInfo(val id: String, val name: String)

/** All actions the keyboard understands, for the key editor's searchable list. Pure Kotlin. */
object ActionCatalog {
    val all: List<ActionInfo> = listOf(
        ActionInfo("shift", "Shift"),
        ActionInfo("ctrl", "Ctrl"),
        ActionInfo("alt", "Alt"),
        ActionInfo("esc", "Escape"),
        ActionInfo("bksp", "Backspace (hold = repeat, swipe left = delete word/line)"),
        ActionInfo("enter", "Enter (auto-indent)"),
        ActionInfo("space", "Space"),
        ActionInfo("tab", "Tab"),
        ActionInfo("undo", "Undo (Ctrl+Z)"),
        ActionInfo("redo", "Redo (Ctrl+Shift+Z)"),
        ActionInfo("copy", "Copy"),
        ActionInfo("paste", "Paste"),
        ActionInfo("hide", "Hide keyboard"),
        ActionInfo("()", "Pair ( )"),
        ActionInfo("[]", "Pair [ ]"),
        ActionInfo("{}", "Pair { }"),
        ActionInfo("select.word", "Select word"),
        ActionInfo("select.line", "Select line"),
        ActionInfo("select.all", "Select all"),
        ActionInfo("line.duplicate", "Duplicate line"),
        ActionInfo("case.camel", "Convert selection to camelCase"),
        ActionInfo("case.snake", "Convert selection to snake_case"),
        ActionInfo("case.kebab", "Convert selection to kebab-case"),
        ActionInfo("case.upper", "Convert selection to UPPER_CASE"),
        ActionInfo("clip.open", "Clipboard history"),
        ActionInfo("compact", "Compact mode on/off"),
        ActionInfo("layout.switch", "Switch layout (tap = next, hold = pick)"),
        ActionInfo("key.left", "Arrow left"),
        ActionInfo("key.right", "Arrow right"),
        ActionInfo("key.up", "Arrow up"),
        ActionInfo("key.down", "Arrow down"),
        ActionInfo("key.home", "Home"),
        ActionInfo("key.end", "End"),
        ActionInfo("key.pgup", "Page up"),
        ActionInfo("key.pgdn", "Page down"),
    ) + (0..5).map { ActionInfo("snippet:$it", "Snippet ${it + 1} of the chosen pack") }

    fun nameOf(id: String): String = all.firstOrNull { it.id == id }?.name ?: id

    /** Actions whose name or id contains [query] (case-insensitive); all of them for a blank query. */
    fun search(query: String): List<ActionInfo> {
        val q = query.trim()
        return if (q.isEmpty()) all else all.filter { it.name.contains(q, true) || it.id.contains(q, true) }
    }
}
