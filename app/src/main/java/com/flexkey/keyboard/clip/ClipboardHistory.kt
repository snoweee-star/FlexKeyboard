package com.flexkey.keyboard.clip

/**
 * In-memory clipboard history (FR-33): newest first, no duplicates, at most [max] entries.
 * Never persisted (NFR-03: clipboard history stays local). Pure Kotlin: no android imports.
 */
class ClipboardHistory(private val max: Int = 20, private val maxLength: Int = 10_000) {
    private val list = ArrayDeque<String>()

    val size get() = list.size

    /** Adds [text] on top. A repeat moves to the top; blank or over-long text is ignored (not truncated). */
    fun add(text: String) {
        if (text.isBlank() || text.length > maxLength) return
        list.remove(text)
        list.addFirst(text)
        while (list.size > max) list.removeLast()
    }

    /** Newest first. */
    fun items(): List<String> = list.toList()

    fun clear() = list.clear()
}
