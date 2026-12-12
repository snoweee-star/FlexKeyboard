package com.flexkey.keyboard.model

/**
 * One popup entry. [label] is drawn; releasing on it types [text] or, if [action] is set,
 * runs that action (e.g. `select.word`, `case.camel`) instead.
 */
data class PopupItem(val label: String, val text: String? = null, val action: String? = null)

/**
 * A key. [label] is what is drawn. What a tap does: [text] if set (types that text), else [action]
 * if set, else the behavior implied by the label (built-in keys like `bksp`, single characters).
 * [popup]: extra entries shown when the key is held; slide to one and release to use it.
 */
data class Key(
    val label: String,
    val w: Float = 1f,
    val popup: List<PopupItem> = emptyList(),
    /** JSON `"snippets": true`: the popup is filled at runtime from the chosen snippet pack. */
    val snippets: Boolean = false,
    val text: String? = null,
    val action: String? = null,
) {
    /** The action id used for built-in behavior (bksp repeat, shift chord, modifier highlight...). */
    val id: String get() = action ?: label
}

data class Layout(val name: String, val rows: List<List<Key>>)
