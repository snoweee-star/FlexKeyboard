package com.flexkey.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.flexkey.keyboard.gesture.GestureEngine
import com.flexkey.keyboard.gesture.GestureEvent
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout
import com.flexkey.keyboard.model.PopupItem
import com.flexkey.keyboard.settings.FlexSettings
import com.flexkey.keyboard.settings.KeyboardTheme

/** Draws the layout and feeds touches to [GestureEngine]; applies its events. */
class KeyboardView(
    context: Context,
    layout: Layout,
    private val onKeyTap: (Key) -> Unit,
    /** [shiftHeld] = another finger is holding the shift key down (chord select). */
    private val onCursorMove: (dx: Int, dy: Int, shiftHeld: Boolean) -> Boolean,
    private val onCursorEnd: () -> Unit,
    /** A popup item was chosen (hold a key, slide, release). */
    private val onPopupPick: (PopupItem) -> Unit,
    private val swipeDelete: SwipeDeleteListener,
    private val clipboardPanel: ClipboardPanelListener,
) : View(context) {
    /** The keys. Replaced by the service when the snippet pack changes. */
    var layout: Layout = layout
        set(value) {
            field = value
            labelScale.clear()
            requestLayout()
            invalidate()
        }

    private val dp = resources.displayMetrics.density
    private var rowHeight = 40 * dp // x heightPercent (settings)
    private val gap = 1.5f * dp
    private var sidePad = 0f // settings
    private var bottomPad = 0f // settings: empty strip under the keys (for ROMs whose navigation bar overlaps the keyboard)
    private val contentHeight get() = height - bottomPad // the part of the view that holds keys

    private val keyPaint = Paint().apply { color = Color.rgb(70, 70, 74) }
    private val dimPaint = Paint().apply { color = Color.rgb(52, 52, 55) }
    private val pressedPaint = Paint().apply { color = Color.rgb(110, 140, 200) }
    private val oncePaint = Paint().apply { color = Color.rgb(90, 110, 150) }
    private val lockedPaint = Paint().apply { color = Color.rgb(60, 130, 90) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.MONOSPACE
        textSize = LABEL_SIZE_DP * dp
        textAlign = Paint.Align.CENTER
    }

    /** Per-key text scale (<= 1) so labels fit their key; cleared when key widths change. */
    private val labelScale = java.util.IdentityHashMap<Key, Float>()

    private var engine = GestureEngine<Key>(stepPx = 18 * dp, edgePx = 22 * dp) // rebuilt from settings
    private val pressed = HashMap<Int, Key?>()
    private var cursorPointers = 0

    /** Pointers whose release must not type: bksp already repeated, or shift used as a held chord. */
    private val suppressTap = HashSet<Int>()
    private val repeats = HashMap<Int, Runnable>()

    private fun startRepeat(id: Int, key: Key) {
        val r = object : Runnable {
            override fun run() {
                suppressTap += id
                onKeyTap(key)
                postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
        repeats[id] = r
        postDelayed(r, REPEAT_DELAY_MS)
    }

    private fun stopRepeat(id: Int) {
        repeats.remove(id)?.let { removeCallbacks(it) }
    }

    // --- Backspace swipe-left: word by word, then the whole line; release deletes. ---

    /** Overlay text while a swipe-delete is active (null = none). */
    private var swipeLabel: String? = null
    private var swipeLevel = 0 // words covered; Int.MAX_VALUE = whole line

    private fun updateSwipe(distance: Float) {
        val toLine = distance >= SWIPE_LINE_DP * dp
        val words = if (toLine) 0 else (distance / (SWIPE_WORD_DP * dp)).toInt()
        val level = if (toLine) Int.MAX_VALUE else words
        if (level == swipeLevel) return
        swipeLevel = level
        swipeLabel = when {
            toLine -> "◀  delete line"
            words == 0 -> "◀  swipe to delete"
            words == 1 -> "◀  delete 1 word"
            else -> "◀  delete $words words"
        }
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        swipeDelete.onUpdate(words, toLine)
    }

    private fun endSwipe(commit: Boolean) {
        swipeLabel = null
        swipeLevel = 0
        swipeDelete.onEnd(commit)
    }

    // --- Clipboard history panel: covers the keyboard; drag to scroll, tap an entry to paste it. ---

    private var clipItems: List<String>? = null // null = panel closed
    private var clipScroll = 0f
    private var panelDownX = 0f
    private var panelDownY = 0f
    private var panelLastY = 0f
    private var panelDragged = false

    fun showClipboard(items: List<String>) {
        clipItems = items
        clipScroll = 0f
        invalidate()
    }

    fun closeClipboard() {
        clipItems = null
        invalidate()
    }

    private fun closeRect() = RectF(width - sidePad - 76 * dp, 3 * dp, width - sidePad - 2 * dp, rowHeight - 3 * dp)
    private fun clearRect() = closeRect().let { RectF(it.left - 82 * dp, it.top, it.left - 6 * dp, it.bottom) }

    private fun panelScrollMax(count: Int) = maxOf(0f, count * rowHeight - (contentHeight - rowHeight))

    private fun panelTouch(e: MotionEvent): Boolean {
        val items = clipItems ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                panelDownX = e.x; panelDownY = e.y; panelLastY = e.y; panelDragged = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!panelDragged && kotlin.math.abs(e.y - panelDownY) > 8 * dp) panelDragged = true
                if (panelDragged) {
                    clipScroll = (clipScroll - (e.y - panelLastY)).coerceIn(0f, panelScrollMax(items.size))
                    invalidate()
                }
                panelLastY = e.y
            }
            MotionEvent.ACTION_UP -> if (!panelDragged) panelTap(e.x, e.y, items)
        }
        return true
    }

    private fun panelTap(x: Float, y: Float, items: List<String>) {
        if (y < rowHeight) {
            when {
                closeRect().contains(x, y) -> closeClipboard()
                clearRect().contains(x, y) -> {
                    clipboardPanel.onClear()
                    clipItems = emptyList()
                    invalidate()
                }
            }
            return
        }
        val i = ((y - rowHeight + clipScroll) / rowHeight).toInt()
        if (i in items.indices) {
            val text = items[i]
            closeClipboard()
            clipboardPanel.onPick(text)
        }
    }

    /** One line of [s] that fits [maxWidth]: newlines shown as ⏎, cut with an ellipsis. */
    private fun clipPreview(s: String, maxWidth: Float): String {
        val line = s.trim().replace("\n", " ⏎ ")
        val n = textPaint.breakText(line, true, maxWidth, null)
        return if (n >= line.length) line else line.take((n - 1).coerceAtLeast(0)) + "…"
    }

    private fun drawClipboardPanel(canvas: Canvas) {
        val items = clipItems ?: return
        canvas.drawColor(palette.bg)
        textPaint.alpha = 255
        textPaint.textSize = LABEL_SIZE_DP * dp
        val headerY = rowHeight / 2 - (textPaint.ascent() + textPaint.descent()) / 2
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("Clipboard (${items.size})", sidePad + 8 * dp, headerY, textPaint)
        textPaint.textAlign = Paint.Align.CENTER
        for ((r, label) in listOf(clearRect() to "clear", closeRect() to "close")) {
            canvas.drawRoundRect(r, 6 * dp, 6 * dp, keyPaint)
            canvas.drawText(label, r.centerX(), headerY, textPaint)
        }
        canvas.save()
        canvas.clipRect(0f, rowHeight, width.toFloat(), contentHeight)
        if (items.isEmpty()) {
            canvas.drawText("Nothing copied yet", width / 2f, rowHeight * 2, textPaint)
        }
        textPaint.textAlign = Paint.Align.LEFT
        val textW = width - 2 * sidePad - 20 * dp
        items.forEachIndexed { i, s ->
            val top = rowHeight + i * rowHeight - clipScroll
            if (top + rowHeight < rowHeight || top > contentHeight) return@forEachIndexed
            canvas.drawRect(sidePad + gap, top + gap, width - sidePad - gap, top + rowHeight - gap, keyPaint)
            val y = top + rowHeight / 2 - (textPaint.ascent() + textPaint.descent()) / 2
            canvas.drawText(clipPreview(s, textW), sidePad + 10 * dp, y, textPaint)
        }
        canvas.restore()
        textPaint.textAlign = Paint.Align.CENTER
    }

    // --- Popups: hold a key with a popup, slide to an item, release to type it. ---

    private class Popup(val key: Key, val left: Float, val top: Float, val cellW: Float, val openX: Float) {
        var selected = 0 // -1 = finger is outside the strip (release cancels)

        /**
         * Popups of actions (select, case convert) select nothing until the finger slides, so a long
         * press that doesn't move can never trigger one by accident.
         */
        val requireSlide = key.popup.any { it.action != null }
        var slid = false
    }

    /** Updates the selection from the finger's x. Action popups ignore it until the finger has slid. */
    private fun updatePopupSelection(p: Popup, x: Float) {
        if (p.requireSlide && !p.slid) {
            if (kotlin.math.abs(x - p.openX) < POPUP_SLIDE_DP * dp) {
                p.selected = -1
                return
            }
            p.slid = true
        }
        p.selected = popupIndexAt(p, x)
    }

    private val popups = HashMap<Int, Popup>()
    private val holds = HashMap<Int, Runnable>()
    private val touchX = HashMap<Int, Float>()

    private val popupBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 33) }

    private fun startHold(id: Int) {
        val r = Runnable {
            holds.remove(id)
            apply(engine.holdElapsed(id))
        }
        holds[id] = r
        postDelayed(r, POPUP_HOLD_MS)
    }

    private fun stopHold(id: Int) {
        holds.remove(id)?.let { removeCallbacks(it) }
    }

    private fun popupIndexAt(p: Popup, x: Float): Int {
        val i = Math.floor(((x - p.left) / p.cellW).toDouble()).toInt()
        return if (i in p.key.popup.indices) i else -1
    }

    /** Builds the strip above [key]'s row (over the row above it), starting at the key's left edge. */
    private fun openPopup(id: Int, key: Key) {
        var keyLeft = 0f
        var keyRight = 0f
        var keyRow = -1
        forEachKey { k, l, r, row -> if (k === key) { keyLeft = l; keyRight = r; keyRow = row } }
        if (keyRow < 1) return // no room above the top row
        val widest = key.popup.maxOf { textPaint.measureText(it.label) }
        val cellW = maxOf(keyRight - keyLeft, widest + 16 * dp, 44 * dp)
        val left = keyLeft.coerceIn(0f, (width - cellW * key.popup.size).coerceAtLeast(0f))
        val x = touchX[id] ?: keyLeft
        val p = Popup(key, left, (keyRow - 1) * rowHeight, cellW, x)
        updatePopupSelection(p, x)
        popups[id] = p
        haptic(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Runs while a cursor drag is active; moves the cursor while a finger rests at the left/right edge. */
    private val edgeRepeat = object : Runnable {
        override fun run() {
            if (!engine.cursorActive) return
            apply(engine.edgeTick())
            postDelayed(this, EDGE_REPEAT_MS)
        }
    }

    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(170, 195, 240)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = 20 * dp
        textAlign = Paint.Align.CENTER
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        engine.viewWidth = w.toFloat()
        labelScale.clear()
    }

    /** State of "shift", "ctrl", "alt" keys. */
    var modifiers: Map<String, ShiftState> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    /** User settings; defaults equal the original fixed behavior. Set by the service. */
    var settings: FlexSettings = FlexSettings()
        set(value) {
            field = value
            applySettings()
        }

    private class Palette(
        val bg: Int, val key: Int, val dim: Int, val pressed: Int, val once: Int, val locked: Int,
        val text: Int, val popupBg: Int, val overlay: Int,
    )

    private val darkPalette = Palette(
        bg = Color.rgb(40, 40, 43), key = Color.rgb(70, 70, 74), dim = Color.rgb(52, 52, 55),
        pressed = Color.rgb(110, 140, 200), once = Color.rgb(90, 110, 150), locked = Color.rgb(60, 130, 90),
        text = Color.WHITE, popupBg = Color.rgb(30, 30, 33), overlay = Color.rgb(170, 195, 240),
    )
    private val lightPalette = Palette(
        bg = Color.rgb(212, 215, 222), key = Color.rgb(250, 250, 252), dim = Color.rgb(232, 233, 238),
        pressed = Color.rgb(150, 180, 235), once = Color.rgb(170, 190, 230), locked = Color.rgb(140, 205, 165),
        text = Color.rgb(30, 30, 34), popupBg = Color.rgb(240, 241, 245), overlay = Color.rgb(40, 70, 140),
    )

    private val amoledPalette = Palette(
        bg = Color.BLACK, key = Color.rgb(28, 28, 30), dim = Color.rgb(16, 16, 18),
        pressed = Color.rgb(90, 120, 190), once = Color.rgb(70, 90, 130), locked = Color.rgb(50, 115, 80),
        text = Color.WHITE, popupBg = Color.rgb(18, 18, 20), overlay = Color.rgb(150, 180, 235),
    )
    private val solarizedPalette = Palette(
        bg = Color.rgb(0, 43, 54), key = Color.rgb(7, 54, 66), dim = Color.rgb(3, 48, 60),
        pressed = Color.rgb(38, 139, 210), once = Color.rgb(42, 100, 130), locked = Color.rgb(133, 153, 0),
        text = Color.rgb(147, 161, 161), popupBg = Color.rgb(0, 34, 43), overlay = Color.rgb(38, 139, 210),
    )

    private var palette = darkPalette

    private fun applySettings() {
        val s = settings
        rowHeight = 40 * dp * s.heightPercent / 100f
        sidePad = s.sidePaddingDp * dp
        bottomPad = s.bottomPaddingDp * dp
        labelScale.clear() // key widths depend on the side padding
        engine =GestureEngine<Key>(stepPx = s.stepDp * dp, slopFraction = s.slop, edgePx = 22 * dp)
            .also { it.viewWidth = width.toFloat() }
        val p = when (s.theme) {
            KeyboardTheme.DARK -> darkPalette
            KeyboardTheme.LIGHT -> lightPalette
            KeyboardTheme.AMOLED -> amoledPalette
            KeyboardTheme.SOLARIZED -> solarizedPalette
        }
        palette = p
        keyPaint.color = p.key
        dimPaint.color = p.dim
        pressedPaint.color = p.pressed
        oncePaint.color = p.once
        lockedPaint.color = p.locked
        textPaint.color = p.text
        popupBgPaint.color = p.popupBg
        overlayPaint.color = p.overlay
        setBackgroundColor(p.bg)
        requestLayout()
        invalidate()
    }

    /** Haptic feedback, unless turned off in settings. */
    private fun haptic(type: Int) {
        if (settings.haptic) performHapticFeedback(type)
    }

    init { applySettings() }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthSpec),
            (rowHeight * layout.rows.size + bottomPad).toInt(),
        )
    }

    /** Calls [block] with each key, its left/right edges and row index. */
    private inline fun forEachKey(block: (Key, Float, Float, Int) -> Unit) {
        layout.rows.forEachIndexed { r, row ->
            // Keys fill the width minus the side margin; touches in the margin hit no key.
            val unit = (width - 2 * sidePad) / row.sumOf { it.w.toDouble() }.toFloat()
            var x = sidePad
            for (key in row) {
                val right = x + key.w * unit
                block(key, x, right, r)
                x = right
            }
        }
    }

    private class Hit(val key: Key, val width: Float)

    private fun hitAt(px: Float, py: Float): Hit? {
        val r = (py / rowHeight).toInt()
        if (py < 0 || r !in layout.rows.indices) return null
        forEachKey { key, left, right, row ->
            if (row == r && px >= left && px < right) return Hit(key, right - left)
        }
        return null
    }

    private fun apply(events: List<GestureEvent<Key>>) {
        for (e in events) when (e) {
            is GestureEvent.Press -> {
                pressed[e.pointerId] = e.key
                e.key?.takeIf { it.id == "bksp" }?.let { startRepeat(e.pointerId, it) }
                if (e.key?.popup?.isNotEmpty() == true) startHold(e.pointerId)
            }
            is GestureEvent.Release -> {
                pressed.remove(e.pointerId)
                stopRepeat(e.pointerId)
                stopHold(e.pointerId)
                popups.remove(e.pointerId)
            }
            is GestureEvent.SwipeStart -> {
                swipeLevel = 0
                swipeLabel = "◀  swipe to delete"
                haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                swipeDelete.onStart()
            }
            is GestureEvent.SwipeMove -> updateSwipe(e.distance)
            is GestureEvent.SwipeEnd -> endSwipe(commit = true)
            is GestureEvent.SwipeCancel -> endSwipe(commit = false)
            is GestureEvent.PopupStart -> openPopup(e.pointerId, e.key)
            is GestureEvent.PopupEnd -> {
                val p = popups[e.pointerId]
                if (p != null && p.selected >= 0) onPopupPick(p.key.popup[p.selected])
            }
            is GestureEvent.Type -> onKeyTap(e.key)
            GestureEvent.CursorStart -> {
                cursorPointers++
                haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                removeCallbacks(edgeRepeat)
                postDelayed(edgeRepeat, EDGE_REPEAT_MS)
            }
            GestureEvent.CursorEnd -> {
                if (cursorPointers > 0) cursorPointers--
                onCursorEnd()
            }
            is GestureEvent.CursorMove -> {
                val shiftIds = pressed.filterValues { it?.id == "shift" }.keys
                suppressTap += shiftIds // held shift acts as a chord, so its release won't toggle
                // No tick when blocked at the text start/end, so hitting the edge feels like a wall.
                if (onCursorMove(e.dx, e.dy, shiftIds.isNotEmpty())) {
                    haptic(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
        }
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (clipItems != null) return panelTouch(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                suppressTap.remove(id)
                val hit = hitAt(e.getX(i), e.getY(i))
                touchX[id] = e.getX(i)
                apply(
                    engine.down(
                        id, e.getX(i), e.getY(i), hit?.key, hit?.width ?: 0f, e.eventTime,
                        hasPopup = hit?.key?.popup?.isNotEmpty() == true,
                        swipeLeft = hit?.key?.id == "bksp",
                    ),
                )
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    touchX[id] = e.getX(i)
                    popups[id]?.let { updatePopupSelection(it, e.getX(i)) }
                    apply(engine.move(id, e.getX(i), e.getY(i), e.eventTime))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                apply(if (suppressTap.remove(id)) engine.cancel(id) else engine.up(id))
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until e.pointerCount) apply(engine.cancel(e.getPointerId(i)))
                suppressTap.clear()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        repeats.values.forEach { removeCallbacks(it) }
        repeats.clear()
        holds.values.forEach { removeCallbacks(it) }
        holds.clear()
        popups.clear()
        removeCallbacks(edgeRepeat)
    }

    private companion object {
        const val LABEL_SIZE_DP = 16f
        const val MIN_LABEL_SCALE = 0.55f // labels never shrink below this fraction of the full size
        const val POPUP_HOLD_MS = 300L // spec §3: hold still >= 300 ms
        const val POPUP_SLIDE_DP = 8f // action popups: finger must move this far sideways before selecting
        const val SWIPE_WORD_DP = 28f // bksp swipe-left: one more word per this much travel
        const val SWIPE_LINE_DP = 220f // ...and the whole line beyond this
        const val REPEAT_DELAY_MS = 400L
        const val REPEAT_INTERVAL_MS = 50L
        const val EDGE_REPEAT_MS = 45L
    }

    override fun onDraw(canvas: Canvas) {
        val textOffset = -(textPaint.ascent() + textPaint.descent()) / 2
        val dimmed = cursorPointers > 0 || swipeLabel != null
        textPaint.alpha = if (dimmed) 110 else 255
        val shifted = (modifiers["shift"] ?: ShiftState.OFF) != ShiftState.OFF
        forEachKey { key, left, right, r ->
            val top = r * rowHeight
            val modState = modifiers[key.id] ?: ShiftState.OFF
            val paint = when {
                key in pressed.values -> pressedPaint
                modState == ShiftState.LOCKED -> lockedPaint
                modState == ShiftState.ONCE -> oncePaint
                dimmed -> dimPaint
                else -> keyPaint
            }
            val text = if (key.label.length == 1 && shifted) key.label.uppercase() else key.label
            canvas.drawRect(left + gap, top + gap, right - gap, top + rowHeight - gap, paint)
            // Long labels (esc, ctrl, compact...) shrink to fit their key; short ones keep the full size.
            val scale = labelScale.getOrPut(key) {
                textPaint.textSize = LABEL_SIZE_DP * dp // measure at full size, not the previous key's
                val room = right - left - 2 * gap - 6 * dp
                (room / textPaint.measureText(key.label)).coerceIn(MIN_LABEL_SCALE, 1f)
            }
            textPaint.textSize = LABEL_SIZE_DP * dp * scale
            val y = top + rowHeight / 2 - (textPaint.ascent() + textPaint.descent()) / 2
            canvas.drawText(text, (left + right) / 2, y, textPaint)
        }
        textPaint.textSize = LABEL_SIZE_DP * dp
        if (dimmed) {
            val selecting = shifted || pressed.values.any { it?.id == "shift" }
            val label = swipeLabel ?: if (selecting) "◀  select  ▶" else "◀  cursor  ▶"
            val oy = -(overlayPaint.ascent() + overlayPaint.descent()) / 2
            canvas.drawText(label, width / 2f, contentHeight / 2f + oy, overlayPaint)
        }
        textPaint.alpha = 255
        val corner = 6 * dp
        for (p in popups.values) {
            val n = p.key.popup.size
            canvas.drawRoundRect(p.left, p.top, p.left + n * p.cellW, p.top + rowHeight, corner, corner, popupBgPaint)
            p.key.popup.forEachIndexed { i, s ->
                val l = p.left + i * p.cellW
                if (i == p.selected) {
                    canvas.drawRoundRect(l + gap, p.top + gap, l + p.cellW - gap, p.top + rowHeight - gap, corner, corner, pressedPaint)
                }
                canvas.drawText(s.label, l + p.cellW / 2, p.top + rowHeight / 2 + textOffset, textPaint)
            }
        }
        drawClipboardPanel(canvas)
    }
}
