package com.flexkey.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.flexkey.keyboard.gesture.GestureEngine
import com.flexkey.keyboard.gesture.GestureEvent
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout

/** Draws the layout and feeds touches to [GestureEngine]; applies its events. */
class KeyboardView(
    context: Context,
    private val layout: Layout,
    private val onKeyTap: (Key) -> Unit,
    /** [shiftHeld] = another finger is holding the shift key down (chord select). */
    private val onCursorMove: (dx: Int, dy: Int, shiftHeld: Boolean) -> Boolean,
    private val onCursorEnd: () -> Unit,
) : View(context) {
    private val dp = resources.displayMetrics.density
    private val rowHeight = 40 * dp
    private val gap = 1.5f * dp

    private val keyPaint = Paint().apply { color = Color.rgb(70, 70, 74) }
    private val dimPaint = Paint().apply { color = Color.rgb(52, 52, 55) }
    private val pressedPaint = Paint().apply { color = Color.rgb(110, 140, 200) }
    private val oncePaint = Paint().apply { color = Color.rgb(90, 110, 150) }
    private val lockedPaint = Paint().apply { color = Color.rgb(60, 130, 90) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.MONOSPACE
        textSize = 16 * dp
        textAlign = Paint.Align.CENTER
    }

    private val engine = GestureEngine<Key>(stepPx = 18 * dp, edgePx = 22 * dp)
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
    }

    /** State of "shift", "ctrl", "alt" keys. */
    var modifiers: Map<String, ShiftState> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    init { setBackgroundColor(Color.rgb(40, 40, 43)) }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthSpec),
            (rowHeight * layout.rows.size).toInt(),
        )
    }

    /** Calls [block] with each key, its left/right edges and row index. */
    private inline fun forEachKey(block: (Key, Float, Float, Int) -> Unit) {
        layout.rows.forEachIndexed { r, row ->
            val unit = width / row.sumOf { it.w.toDouble() }.toFloat()
            var x = 0f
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
                e.key?.takeIf { it.label == "bksp" }?.let { startRepeat(e.pointerId, it) }
            }
            is GestureEvent.Release -> {
                pressed.remove(e.pointerId)
                stopRepeat(e.pointerId)
            }
            is GestureEvent.Type -> onKeyTap(e.key)
            GestureEvent.CursorStart -> {
                cursorPointers++
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                removeCallbacks(edgeRepeat)
                postDelayed(edgeRepeat, EDGE_REPEAT_MS)
            }
            GestureEvent.CursorEnd -> {
                if (cursorPointers > 0) cursorPointers--
                onCursorEnd()
            }
            is GestureEvent.CursorMove -> {
                val shiftIds = pressed.filterValues { it?.label == "shift" }.keys
                suppressTap += shiftIds // held shift acts as a chord, so its release won't toggle
                // No tick when blocked at the text start/end, so hitting the edge feels like a wall.
                if (onCursorMove(e.dx, e.dy, shiftIds.isNotEmpty())) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
        }
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                suppressTap.remove(id)
                val hit = hitAt(e.getX(i), e.getY(i))
                apply(engine.down(id, e.getX(i), e.getY(i), hit?.key, hit?.width ?: 0f, e.eventTime))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) apply(engine.move(e.getPointerId(i), e.getX(i), e.getY(i), e.eventTime))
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
        removeCallbacks(edgeRepeat)
    }

    private companion object {
        const val REPEAT_DELAY_MS = 400L
        const val REPEAT_INTERVAL_MS = 50L
        const val EDGE_REPEAT_MS = 45L
    }

    override fun onDraw(canvas: Canvas) {
        val textOffset = -(textPaint.ascent() + textPaint.descent()) / 2
        val dimmed = cursorPointers > 0
        textPaint.alpha = if (dimmed) 110 else 255
        val shifted = (modifiers["shift"] ?: ShiftState.OFF) != ShiftState.OFF
        forEachKey { key, left, right, r ->
            val top = r * rowHeight
            val modState = modifiers[key.label] ?: ShiftState.OFF
            val paint = when {
                key in pressed.values -> pressedPaint
                modState == ShiftState.LOCKED -> lockedPaint
                modState == ShiftState.ONCE -> oncePaint
                dimmed -> dimPaint
                else -> keyPaint
            }
            val text = if (key.label.length == 1 && shifted) key.label.uppercase() else key.label
            canvas.drawRect(left + gap, top + gap, right - gap, top + rowHeight - gap, paint)
            canvas.drawText(text, (left + right) / 2, top + rowHeight / 2 + textOffset, textPaint)
        }
        if (dimmed) {
            val selecting = shifted || pressed.values.any { it?.label == "shift" }
            val label = if (selecting) "◀  select  ▶" else "◀  cursor  ▶"
            val oy = -(overlayPaint.ascent() + overlayPaint.descent()) / 2
            canvas.drawText(label, width / 2f, height / 2f + oy, overlayPaint)
        }
    }
}
