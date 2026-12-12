package com.flexkey.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.flexkey.keyboard.layout.LayoutLoader
import com.flexkey.keyboard.model.Key

class FlexKeyService : InputMethodService() {
    private var view: KeyboardView? = null

    /** One-shot / lock state for "shift", "ctrl", "alt". */
    private val mods = mutableMapOf("shift" to ShiftState.OFF, "ctrl" to ShiftState.OFF, "alt" to ShiftState.OFF)
    private val lastModTap = mutableMapOf("shift" to 0L, "ctrl" to 0L, "alt" to 0L)

    override fun onCreateInputView(): View =
        KeyboardView(this, LayoutLoader.load(this), ::onKeyTap, ::onCursorMove, ::onCursorEnd).also {
            view = it
            it.modifiers = mods.toMap()
        }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        mods.keys.forEach { mods[it] = ShiftState.OFF }
        publishMods()
        editorHasText = null
    }

    private fun on(name: String) = mods.getValue(name) != ShiftState.OFF
    private fun publishMods() { view?.modifiers = mods.toMap() }

    /** Tap = one-shot, double-tap = lock, tap again = off. */
    private fun onModTap(name: String) {
        val now = SystemClock.uptimeMillis()
        val cur = mods.getValue(name)
        mods[name] = when {
            cur == ShiftState.OFF -> ShiftState.ONCE
            cur == ShiftState.ONCE && now - lastModTap.getValue(name) < DOUBLE_TAP_MS -> ShiftState.LOCKED
            else -> ShiftState.OFF
        }
        lastModTap[name] = now
        publishMods()
    }

    /** Clears one-shot modifiers after a non-modifier key; locked ones stay. */
    private fun consumeOneShots() {
        var changed = false
        for (k in mods.keys) if (mods[k] == ShiftState.ONCE) { mods[k] = ShiftState.OFF; changed = true }
        if (changed) publishMods()
    }

    private fun onKeyTap(key: Key) {
        val ic = currentInputConnection ?: return
        when (key.label) {
            "shift", "ctrl", "alt" -> onModTap(key.label)
            "hide" -> requestHideSelf(0)
            "compact", "main ▾" -> Unit // phase 22
            "esc" -> { sendKey(ic, KeyEvent.KEYCODE_ESCAPE, ctrlAltMeta()); consumeOneShots() }
            "bksp" -> { sendKey(ic, KeyEvent.KEYCODE_DEL, ctrlAltMeta()); consumeOneShots() }
            "enter" -> { sendKey(ic, KeyEvent.KEYCODE_ENTER, ctrlAltMeta()); consumeOneShots() }
            "space" -> typeText(ic, " ", KeyEvent.KEYCODE_SPACE)
            "tab" -> typeText(ic, "\t", KeyEvent.KEYCODE_TAB)
            "undo" -> { sendKey(ic, KeyEvent.KEYCODE_Z, CTRL_META); consumeOneShots() }
            "redo" -> { sendKey(ic, KeyEvent.KEYCODE_Z, CTRL_META or SHIFT_META); consumeOneShots() }
            "copy" -> { ic.performContextMenuAction(android.R.id.copy); consumeOneShots() }
            "paste" -> { ic.performContextMenuAction(android.R.id.paste); consumeOneShots() }
            "()", "[]", "{}" -> typePair(ic, key.label[0], key.label[1])
            else -> if (key.label.length == 1) typeText(ic, key.label, charKeyCode(key.label[0]))
        }
    }

    /**
     * Sends arrow keys; dx positive = right, dy positive = down. Returns true if any key was sent.
     * Stops at the text start/end: an arrow the editor can't use there would move focus out of the field.
     */
    private fun onCursorMove(dx: Int, dy: Int, shiftHeld: Boolean): Boolean {
        val ic = currentInputConnection ?: return false
        val meta = if (on("shift") || shiftHeld) SHIFT_META else 0 // shift active/held = extend selection
        var sent = false
        fun send(n: Int, forward: Boolean, code: Int) {
            for (i in 0 until kotlin.math.abs(n)) {
                if (atTextEdge(ic, forward)) return
                sendKey(ic, code, meta)
                sent = true
            }
        }
        if (dx != 0) send(dx, dx > 0, if (dx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
        if (dy != 0) send(dy, dy > 0, if (dy > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP)
        return sent
    }

    /** Whether this editor reports its text (null = not checked yet for the current field). */
    private var editorHasText: Boolean? = null

    /**
     * True if there is no text in that direction. InputConnection calls run in order, so this sees
     * the result of arrows sent before it. Editors that don't expose text (e.g. Termux: no
     * extracted text) are never blocked; they don't move focus on arrows anyway.
     */
    private fun atTextEdge(ic: InputConnection, forward: Boolean): Boolean {
        val hasText = editorHasText
            ?: (ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 1 }, 0) != null)
                .also { editorHasText = it }
        if (!hasText) return false
        val t = if (forward) ic.getTextAfterCursor(1, 0) else ic.getTextBeforeCursor(1, 0)
        return t.isNullOrEmpty()
    }

    /** A one-shot shift covers one whole drag, then clears. */
    private fun onCursorEnd() = consumeOneShots()

    private fun ctrlAltMeta(): Int =
        (if (on("ctrl")) CTRL_META else 0) or (if (on("alt")) ALT_META else 0)

    private fun charKeyCode(c: Char): Int = when (c) {
        in 'a'..'z' -> KeyEvent.KEYCODE_A + (c - 'a')
        in 'A'..'Z' -> KeyEvent.KEYCODE_A + (c - 'A')
        in '0'..'9' -> KeyEvent.KEYCODE_0 + (c - '0')
        else -> KeyEvent.KEYCODE_UNKNOWN
    }

    private fun sendKey(ic: InputConnection, code: Int, meta: Int) {
        val t = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
    }

    /** With ctrl/alt active (and a known keycode) sends a real key event; otherwise commits text. */
    private fun typeText(ic: InputConnection, text: String, keyCode: Int) {
        val meta = ctrlAltMeta()
        if (meta != 0 && keyCode != KeyEvent.KEYCODE_UNKNOWN) {
            sendKey(ic, keyCode, meta or (if (on("shift")) SHIFT_META else 0))
        } else {
            ic.commitText(if (on("shift")) text.uppercase() else text, 1)
        }
        consumeOneShots()
    }

    /** Inserts open+close and leaves the cursor between them (newCursorPosition 0 = before the close char). */
    private fun typePair(ic: InputConnection, open: Char, close: Char) {
        ic.beginBatchEdit()
        ic.commitText(open.toString(), 1)
        ic.commitText(close.toString(), 0)
        ic.endBatchEdit()
        consumeOneShots()
    }

    private companion object {
        const val DOUBLE_TAP_MS = 300L
        const val CTRL_META = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val ALT_META = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        const val SHIFT_META = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    }
}
