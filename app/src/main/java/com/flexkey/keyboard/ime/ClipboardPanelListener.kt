package com.flexkey.keyboard.ime

/** The clipboard history panel drawn by [KeyboardView]. */
interface ClipboardPanelListener {
    /** An entry was tapped: paste it. The panel closes itself. */
    fun onPick(text: String)

    /** "clear" was tapped: forget all entries. */
    fun onClear()
}
