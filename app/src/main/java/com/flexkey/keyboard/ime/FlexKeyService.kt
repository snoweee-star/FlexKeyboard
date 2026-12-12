package com.flexkey.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import com.flexkey.keyboard.layout.LayoutLoader
import com.flexkey.keyboard.model.Key

class FlexKeyService : InputMethodService() {
    private var view: KeyboardView? = null
    private var shift = ShiftState.OFF
        set(value) {
            field = value
            view?.shiftState = value
        }
    private var lastShiftTap = 0L

    override fun onCreateInputView(): View =
        KeyboardView(this, LayoutLoader.load(this), ::onKeyTap).also {
            view = it
            it.shiftState = shift
        }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        shift = ShiftState.OFF
    }

    private fun onKeyTap(key: Key) {
        val ic = currentInputConnection ?: return
        when (key.label) {
            "shift" -> onShiftTap()
            "bksp" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            "enter" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            "space" -> typeText(ic, " ")
            "tab" -> typeText(ic, "\t")
            else -> if (key.label.length == 1) typeText(ic, key.label)
        }
    }

    private fun typeText(ic: android.view.inputmethod.InputConnection, text: String) {
        ic.commitText(if (shift != ShiftState.OFF) text.uppercase() else text, 1)
        if (shift == ShiftState.ONCE) shift = ShiftState.OFF
    }

    /** Tap = one-shot, double-tap = lock, tap again = off. */
    private fun onShiftTap() {
        val now = SystemClock.uptimeMillis()
        shift = when {
            shift == ShiftState.OFF -> ShiftState.ONCE
            shift == ShiftState.ONCE && now - lastShiftTap < DOUBLE_TAP_MS -> ShiftState.LOCKED
            else -> ShiftState.OFF
        }
        lastShiftTap = now
    }

    private companion object {
        const val DOUBLE_TAP_MS = 300L
    }
}
