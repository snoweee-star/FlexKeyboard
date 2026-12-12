package com.flexkey.keyboard.ime

/** Backspace swipe-left: the view reports how much to delete; the service previews and applies it. */
interface SwipeDeleteListener {
    fun onStart()

    /** [words] words back, or the whole line when [toLine]. 0 words = nothing yet. */
    fun onUpdate(words: Int, toLine: Boolean)

    /** [commit] = delete what [onUpdate] last described; false = cancel and restore the cursor. */
    fun onEnd(commit: Boolean)
}
