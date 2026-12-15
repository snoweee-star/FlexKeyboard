package com.flexkey.keyboard.ime

import android.content.ClipboardManager
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.Toast
import com.flexkey.keyboard.clip.ClipboardHistory
import com.flexkey.keyboard.layout.LayoutRepository
import com.flexkey.keyboard.profile.Presets
import com.flexkey.keyboard.profile.ProfileKind
import com.flexkey.keyboard.profile.Profiles
import com.flexkey.keyboard.profile.TextRules
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout
import com.flexkey.keyboard.snippets.Snippets
import com.flexkey.keyboard.model.PopupItem
import com.flexkey.keyboard.settings.FlexSettings
import com.flexkey.keyboard.settings.SettingsStore
import com.flexkey.keyboard.textops.Edit
import com.flexkey.keyboard.textops.TextOps

class FlexKeyService : InputMethodService() {
    private var view: KeyboardView? = null

    /** One-shot / lock state for "shift", "ctrl", "alt". */
    private val mods = mutableMapOf("shift" to ShiftState.OFF, "ctrl" to ShiftState.OFF, "alt" to ShiftState.OFF)
    private val lastModTap = mutableMapOf("shift" to 0L, "ctrl" to 0L, "alt" to 0L)

    private lateinit var store: SettingsStore
    private var settings = FlexSettings()

    /** Held strongly: SharedPreferences keeps listeners weakly. Applies changes made in the settings screen. */
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        settings = store.load()
        view?.settings = settings
        publishMods() // compact is shown as active
        val rev = store.layoutRevision()
        if (rev != seenLayoutRevision) { // a layout was imported or reset in the settings screen
            seenLayoutRevision = rev
            loadBaseLayout()
        }
        applyProfile(currentInputEditorInfo?.packageName) // overrides may have changed
        view?.layout = layoutFor(settings)
    }

    private lateinit var layoutRepo: LayoutRepository
    private var baseLayout: Layout? = null
    private var seenLayoutRevision = 0

    /** The active layout (imported or built-in). Never throws: a bad custom file falls back with a toast (NFR-07). */
    private fun loadBaseLayout(): Layout {
        val loaded = layoutRepo.load()
        loaded.customError?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        return loaded.layout.also { baseLayout = it }
    }

    /** The layout with the `tab` key's popup filled from the chosen snippet pack (FR-32). */
    private fun layoutFor(s: FlexSettings): Layout {
        val base = baseLayout ?: loadBaseLayout()
        val items = Snippets.pack(s.snippetPack).mapIndexed { i, sn -> PopupItem(sn.label, action = "snippet:$i") }
        val layoutItems = Presets.names.map { PopupItem(it, action = "layout:$it") }
        // Compact mode (FR-45) hides the symbol row (R1) and the action row (the last one).
        val last = base.rows.lastIndex
        val rows = if (s.compact && base.rows.size >= 5) base.rows.filterIndexed { i, _ -> i != 1 && i != last } else base.rows
        val layout = base.copy(rows = rows.map { row ->
            row.map { key ->
                when {
                    key.snippets -> key.copy(popup = items)
                    // The top bar's layout switcher shows the active layout and lists them on hold.
                    key.id == "main ▾" || key.id == "layout.switch" ->
                        key.copy(label = "${s.layoutName} ▾", action = "layout.switch", popup = layoutItems)
                    else -> key
                }
            }
        })
        val withPreset = Presets.apply(layout, s.layoutName)
        // Terminal apps get an extra row with | ~ $ and the arrow keys (FR-40), unless a preset already adds one.
        return if (profile == ProfileKind.TERMINAL && s.layoutName == Presets.MAIN) Profiles.terminalLayout(withPreset) else withPreset
    }

    // --- App profiles (FR-40): chosen from the focused app's package name each time input starts ---

    private var profile = ProfileKind.DEFAULT
    private var rules = TextRules.ALL

    private fun applyProfile(packageName: String?) {
        val kind = Profiles.kindFor(packageName, settings.profileOverrides)
        rules = Profiles.rulesFor(kind, packageName)
        if (kind != profile) {
            profile = kind
            view?.layout = layoutFor(settings)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = SettingsStore(this)
        settings = store.load()
        layoutRepo = LayoutRepository(this)
        seenLayoutRevision = store.layoutRevision()
        store.register(prefsListener)
        clipboardManager = getSystemService(ClipboardManager::class.java)
        clipboardManager?.addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        store.unregister(prefsListener)
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    // --- Clipboard history (FR-33, NFR-03): in memory only, never from password fields ---

    private val clipboard = ClipboardHistory()
    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { recordClip() }

    private val clipPanel = object : ClipboardPanelListener {
        override fun onPick(text: String) {
            currentInputConnection?.commitText(text, 1)
        }

        override fun onClear() = clipboard.clear()
    }

    /** True while the focused field is a password field (any password variation of text or number). */
    private fun inPasswordField(): Boolean {
        if (!currentInputStarted) return false
        val t = currentInputEditorInfo?.inputType ?: return false
        val variation = t and InputType.TYPE_MASK_VARIATION
        return when (t and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun recordClip() {
        // Reading the clipboard makes Android show a "pasted from your clipboard" toast, so this
        // only runs when the user opted in to recording other apps' copies.
        if (!settings.recordOtherApps || inPasswordField()) return
        try {
            val clip = clipboardManager?.primaryClip ?: return
            // Android 13+ marks copies from password managers etc. as sensitive.
            if (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true) return
            if (clip.itemCount == 0) return
            clip.getItemAt(0).coerceToText(this)?.toString()?.let { clipboard.add(it) }
        } catch (_: SecurityException) {
            // Not allowed to read the clipboard right now (not the active keyboard): record nothing.
        }
    }

    override fun onCreateInputView(): View =
        KeyboardView(this, layoutFor(settings), ::onKeyTap, ::onCursorMove, ::onCursorEnd, ::onPopupPick, swipeDelete, clipPanel).also {
            view = it
            it.settings = settings
            it.modifiers = modifiersNow()
        }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        mods.keys.forEach { mods[it] = ShiftState.OFF }
        publishMods()
        view?.closeClipboard()
        editorHasText = null
        applyProfile(attribute?.packageName)
    }

    private fun on(name: String) = mods.getValue(name) != ShiftState.OFF
    /** Modifier states for the view, plus `compact` shown as active (highlighted) while compact mode is on. */
    private fun modifiersNow(): Map<String, ShiftState> =
        mods.toMap() + ("compact" to if (settings.compact) ShiftState.LOCKED else ShiftState.OFF)

    private fun publishMods() { view?.modifiers = modifiersNow() }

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
        // A key edited to type fixed text (key editor): typed exactly as written.
        key.text?.let { ic.commitText(it, 1); consumeOneShots(); return }
        val id = key.id // the key's action, else its label
        when (id) {
            "shift", "ctrl", "alt" -> onModTap(id)
            "hide" -> requestHideSelf(0)
            "compact" -> store.save(settings.copy(compact = !settings.compact)) // FR-45; the pref listener applies it
            "main ▾", "layout.switch" -> store.save(settings.copy(layoutName = Presets.next(settings.layoutName)))
            "esc" -> { sendKey(ic, KeyEvent.KEYCODE_ESCAPE, ctrlAltMeta()); consumeOneShots() }
            "bksp" -> backspace(ic)
            "enter" -> enter(ic)
            "space" -> typeText(ic, " ", KeyEvent.KEYCODE_SPACE)
            "tab" -> typeText(ic, "\t", KeyEvent.KEYCODE_TAB)
            "undo" -> { sendKey(ic, KeyEvent.KEYCODE_Z, CTRL_META); consumeOneShots() }
            "redo" -> { sendKey(ic, KeyEvent.KEYCODE_Z, CTRL_META or SHIFT_META); consumeOneShots() }
            "copy" -> {
                // Record from the selection itself: no clipboard read, so no Android toast.
                if (!inPasswordField()) ic.getSelectedText(0)?.toString()?.let { clipboard.add(it) }
                ic.performContextMenuAction(android.R.id.copy)
                consumeOneShots()
            }
            "paste" -> { ic.performContextMenuAction(android.R.id.paste); consumeOneShots() }
            "()", "[]", "{}" -> typePair(ic, id[0], id[1])
            else -> if (id.length == 1) typeText(ic, id, charKeyCode(id[0])) else runAction(ic, id) // popup-style actions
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

    /**
     * Backspace swipe-left. While swiping, the text to delete is highlighted (setSelection) when the
     * editor reports absolute offsets; otherwise it is only deleted on release. Release deletes,
     * cancel restores the cursor. Ignored if a selection already exists (nothing is deleted).
     */
    private val swipeDelete = object : SwipeDeleteListener {
        private var before = ""      // text before the cursor when the swipe began
        private var anchor = -1      // absolute cursor offset, -1 = no live preview
        private var hadSelection = false
        private var count = 0        // chars currently covered

        // Terminals (Termux) don't expose their text, so the amount can't be measured. There the swipe
        // sends the shell's own shortcuts on release: Ctrl+W per word, Ctrl+U for the whole line.
        private var useShellKeys = false
        private var shellWords = 0
        private var shellLine = false

        override fun onStart() {
            useShellKeys = profile == ProfileKind.TERMINAL
            shellWords = 0
            shellLine = false
            count = 0
            anchor = -1
            before = ""
            if (useShellKeys) return
            val ic = currentInputConnection ?: return
            val ext = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 1 }, 0)
            hadSelection = if (ext != null) ext.selectionStart != ext.selectionEnd
            else !ic.getSelectedText(0).isNullOrEmpty()
            if (hadSelection) return
            if (ext != null) anchor = ext.startOffset + ext.selectionEnd
            before = ic.getTextBeforeCursor(MAX_SWIPE_LOOKBACK, 0)?.toString() ?: ""
        }

        override fun onUpdate(words: Int, toLine: Boolean) {
            if (useShellKeys) {
                shellWords = words
                shellLine = toLine
                return
            }
            if (hadSelection) return
            val n = if (toLine) TextOps.lineBackLength(before) else TextOps.wordsBackLength(before, words)
            if (n == count) return
            count = n
            if (anchor >= 0) currentInputConnection?.setSelection(anchor - n, anchor)
        }

        override fun onEnd(commit: Boolean) {
            val ic = currentInputConnection
            if (useShellKeys) {
                if (ic != null && commit) {
                    if (shellLine) sendKey(ic, KeyEvent.KEYCODE_U, CTRL_META)
                    else repeat(shellWords.coerceAtMost(MAX_SHELL_WORDS)) { sendKey(ic, KeyEvent.KEYCODE_W, CTRL_META) }
                    consumeOneShots()
                }
                useShellKeys = false
                shellWords = 0
                shellLine = false
                return
            }
            if (ic != null && !hadSelection && count > 0) {
                if (!commit) {
                    if (anchor >= 0) ic.setSelection(anchor, anchor)
                } else {
                    if (anchor >= 0) sendKey(ic, KeyEvent.KEYCODE_DEL, 0) // deletes the highlighted selection
                    else ic.deleteSurroundingText(count, 0)
                    consumeOneShots()
                }
            }
            count = 0
            anchor = -1
            before = ""
            hadSelection = false
        }
    }

    /** A popup item was chosen: type it like a key (a lone `)` still skips an existing `)`). */
    private fun onPopupPick(item: PopupItem) {
        val ic = currentInputConnection ?: return
        item.action?.let { runAction(ic, it); return }
        val text = item.text ?: return
        typeText(ic, text, if (text.length == 1) charKeyCode(text[0]) else KeyEvent.KEYCODE_UNKNOWN)
    }

    /** Absolute selection offsets (start <= end), or null if the editor doesn't report them (e.g. Termux). */
    private fun selectionOffsets(ic: InputConnection): Pair<Int, Int>? {
        val ext = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 1 }, 0) ?: return null
        val a = ext.startOffset + ext.selectionStart
        val b = ext.startOffset + ext.selectionEnd
        return minOf(a, b) to maxOf(a, b)
    }

    /** Popup actions (FR-30, FR-31). Ones needing offsets do nothing where the editor gives none. */
    private fun runAction(ic: InputConnection, action: String) {
        when (action) {
            "key.left" -> sendNavKey(ic, KeyEvent.KEYCODE_DPAD_LEFT)
            "key.right" -> sendNavKey(ic, KeyEvent.KEYCODE_DPAD_RIGHT)
            "key.up" -> sendNavKey(ic, KeyEvent.KEYCODE_DPAD_UP)
            "key.down" -> sendNavKey(ic, KeyEvent.KEYCODE_DPAD_DOWN)
            "key.home" -> sendNavKey(ic, KeyEvent.KEYCODE_MOVE_HOME)
            "key.end" -> sendNavKey(ic, KeyEvent.KEYCODE_MOVE_END)
            "key.pgup" -> sendNavKey(ic, KeyEvent.KEYCODE_PAGE_UP)
            "key.pgdn" -> sendNavKey(ic, KeyEvent.KEYCODE_PAGE_DOWN)
            "clip.open" -> view?.showClipboard(clipboard.items())
            "select.all" -> ic.performContextMenuAction(android.R.id.selectAll)
            "select.word" -> selectSpan(ic, line = false)
            "select.line" -> selectSpan(ic, line = true)
            "line.duplicate" -> duplicateLine(ic)
            "case.camel" -> convertSelection(ic, TextOps.CaseStyle.CAMEL)
            "case.snake" -> convertSelection(ic, TextOps.CaseStyle.SNAKE)
            "case.kebab" -> convertSelection(ic, TextOps.CaseStyle.KEBAB)
            "case.upper" -> convertSelection(ic, TextOps.CaseStyle.UPPER)
            else -> when {
                action.startsWith("snippet:") -> insertSnippet(ic, action.removePrefix("snippet:").toIntOrNull())
                action.startsWith("layout:") -> action.removePrefix("layout:").takeIf { it in Presets.names }
                    ?.let { store.save(settings.copy(layoutName = it)) }
            }
        }
        consumeOneShots()
    }

    /**
     * Inserts snippet [index] of the chosen pack with the cursor at its `$|`. Lines after the first
     * keep the current line's indent. In single-line fields the snippet is flattened to one line.
     */
    private fun insertSnippet(ic: InputConnection, index: Int?) {
        val snippet = Snippets.pack(settings.snippetPack).getOrNull(index ?: return) ?: return
        val multiLine = (currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        val template = if (multiLine) snippet.template else snippet.template.replace(Regex("\n\t*"), " ")
        val line = ic.getTextBeforeCursor(MAX_LINE_LOOKBACK, 0)?.toString().orEmpty().substringAfterLast('\n')
        val baseIndent = line.takeWhile { it == ' ' || it == '\t' }
        val (before, after) = Snippets.expand(template, baseIndent, settings.indent.text)
        ic.beginBatchEdit()
        ic.commitText(before, 1)
        if (after.isNotEmpty()) ic.commitText(after, 0) // cursor stays before this part
        ic.endBatchEdit()
    }

    /** An arrow / Home / End / Page key with the active ctrl/alt (and shift, to extend a selection). */
    private fun sendNavKey(ic: InputConnection, code: Int) =
        sendKey(ic, code, ctrlAltMeta() or (if (on("shift")) SHIFT_META else 0))

    /** Selects the word or line around the cursor. Skipped if something is already selected. */
    private fun selectSpan(ic: InputConnection, line: Boolean) {
        val (start, end) = selectionOffsets(ic) ?: return
        if (start != end) return
        val before = ic.getTextBeforeCursor(MAX_SWIPE_LOOKBACK, 0)?.toString()
        val after = ic.getTextAfterCursor(MAX_SWIPE_LOOKBACK, 0)?.toString()
        val span = (if (line) TextOps.lineSpan(before, after) else TextOps.wordSpan(before, after)) ?: return
        if (span.first + span.second == 0) return
        ic.setSelection(start - span.first, start + span.second)
    }

    /** Copies the current line below itself and puts the cursor at the same column in the copy. */
    private fun duplicateLine(ic: InputConnection) {
        val before = ic.getTextBeforeCursor(MAX_SWIPE_LOOKBACK, 0)?.toString() ?: return
        val after = ic.getTextAfterCursor(MAX_SWIPE_LOOKBACK, 0)?.toString() ?: return
        // A line longer than what we read can't be copied exactly: do nothing rather than corrupt it.
        if (!before.contains('\n') && before.length >= MAX_SWIPE_LOOKBACK) return
        if (!after.contains('\n') && after.length >= MAX_SWIPE_LOOKBACK) return
        val (back, forward) = TextOps.lineSpan(before, after)
        val lineBefore = before.takeLast(back)
        val lineAfter = after.take(forward)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(0, forward)
        ic.commitText(lineAfter + "\n" + lineBefore, 1)
        ic.commitText(lineAfter, 0)
        ic.endBatchEdit()
    }

    /** Converts the selected text (e.g. `user_name` -> `userName`) and keeps it selected where possible. */
    private fun convertSelection(ic: InputConnection, style: TextOps.CaseStyle) {
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isEmpty()) return
        val offsets = selectionOffsets(ic)
        val converted = TextOps.convertCase(selected, style)
        ic.commitText(converted, 1)
        if (offsets != null) ic.setSelection(offsets.first, offsets.first + converted.length)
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
        } else if (rules.skipClose && text.length == 1 &&
            TextOps.typeChar(text[0], ic.getTextAfterCursor(1, 0)?.toString()) == Edit.SkipOver
        ) {
            sendKey(ic, KeyEvent.KEYCODE_DPAD_RIGHT, 0) // FR-22: skip the existing close char
        } else {
            ic.commitText(if (on("shift")) text.uppercase() else text, 1)
        }
        consumeOneShots()
    }

    /** Backspace: deletes both chars of an empty pair `(|)`, otherwise a normal DEL. */
    private fun backspace(ic: InputConnection) {
        if (ctrlAltMeta() == 0) {
            val selected = ic.getSelectedText(0)?.toString()
            val pair = if (!rules.pairDelete) Edit.None else TextOps.backspace(
                ic.getTextBeforeCursor(1, 0)?.toString(),
                ic.getTextAfterCursor(1, 0)?.toString(),
                selected,
            )
            if (pair == Edit.DeletePair) {
                ic.deleteSurroundingText(1, 1)
                consumeOneShots()
                return
            }
            // FR-25: inside leading whitespace, remove one indent level.
            val smart = if (!rules.smartBackspace) Edit.None else TextOps.smartBackspace(
                ic.getTextBeforeCursor(MAX_LINE_LOOKBACK, 0)?.toString(), selected, settings.indent.text,
            )
            if (smart is Edit.DeleteBefore) {
                ic.deleteSurroundingText(smart.count, 0)
                consumeOneShots()
                return
            }
        }
        sendKey(ic, KeyEvent.KEYCODE_DEL, ctrlAltMeta())
        consumeOneShots()
    }

    /**
     * Enter: auto-indent (FR-24) in multi-line editors. Falls back to a plain Enter key when no
     * rule applies, the app gives no text (Termux), the field is single-line, or ctrl/alt is active.
     */
    private fun enter(ic: InputConnection) {
        val multiLine = (currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (multiLine && rules.autoIndent && ctrlAltMeta() == 0) {
            val edit = TextOps.enter(
                ic.getTextBeforeCursor(MAX_LINE_LOOKBACK, 0)?.toString(),
                ic.getTextAfterCursor(1, 0)?.toString(),
                settings.indent.text,
            )
            if (edit is Edit.Insert) {
                ic.beginBatchEdit()
                ic.commitText(edit.text, 1)
                if (edit.trailing.isNotEmpty()) ic.commitText(edit.trailing, 0)
                ic.endBatchEdit()
                consumeOneShots()
                return
            }
        }
        sendKey(ic, KeyEvent.KEYCODE_ENTER, ctrlAltMeta())
        consumeOneShots()
    }

    /**
     * Inserts open+close and leaves the cursor between them (newCursorPosition 0 = before the close char).
     * With a selection, wraps it instead: `abc` -> `[abc]`.
     */
    private fun typePair(ic: InputConnection, open: Char, close: Char) {
        val wrap = if (!rules.wrap) Edit.None else TextOps.wrap(open, close, ic.getSelectedText(0)?.toString())
        if (wrap is Edit.Replace) {
            ic.commitText(wrap.text, 1)
        } else {
            ic.beginBatchEdit()
            ic.commitText(open.toString(), 1)
            ic.commitText(close.toString(), 0)
            ic.endBatchEdit()
        }
        consumeOneShots()
    }

    private companion object {
        const val DOUBLE_TAP_MS = 300L
        const val MAX_SHELL_WORDS = 20 // cap for the terminal swipe-delete (Ctrl+W presses)
        const val MAX_SWIPE_LOOKBACK = 2000 // chars read for swipe-delete (a line, or several words)
        const val MAX_LINE_LOOKBACK = 200// chars of text before the cursor read to find the current line
        const val CTRL_META = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        const val ALT_META = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        const val SHIFT_META = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    }
}
