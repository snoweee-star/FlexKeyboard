package com.flexkey.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout

/** Phase 3: draws the layout, highlights the pressed key, reports a tap on release. */
class KeyboardView(
    context: Context,
    private val layout: Layout,
    private val onKeyTap: (Key) -> Unit,
) : View(context) {
    private val dp = resources.displayMetrics.density
    private val rowHeight = 40 * dp
    private val gap = 1.5f * dp

    private val keyPaint = Paint().apply { color = Color.rgb(70, 70, 74) }
    private val pressedPaint = Paint().apply { color = Color.rgb(110, 140, 200) }
    private val oncePaint = Paint().apply { color = Color.rgb(90, 110, 150) }
    private val lockedPaint = Paint().apply { color = Color.rgb(60, 130, 90) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.MONOSPACE
        textSize = 16 * dp
        textAlign = Paint.Align.CENTER
    }

    private var pressed: Key? = null

    var shiftState: ShiftState = ShiftState.OFF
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

    /** Calls [block] with each key and its left/right edges and row index. */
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

    private fun keyAt(px: Float, py: Float): Key? {
        val r = (py / rowHeight).toInt()
        if (py < 0 || r !in layout.rows.indices) return null
        forEachKey { key, left, right, row ->
            if (row == r && px >= left && px < right) return key
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = keyAt(e.x, e.y)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                // Type only if the finger is still on the key it went down on.
                val key = pressed
                if (key != null && keyAt(e.x, e.y) === key) onKeyTap(key)
                pressed = null
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val textOffset = -(textPaint.ascent() + textPaint.descent()) / 2
        forEachKey { key, left, right, r ->
            val top = r * rowHeight
            val isShift = key.label == "shift"
            val paint = when {
                key === pressed -> pressedPaint
                isShift && shiftState == ShiftState.LOCKED -> lockedPaint
                isShift && shiftState == ShiftState.ONCE -> oncePaint
                else -> keyPaint
            }
            val text = if (key.label.length == 1 && shiftState != ShiftState.OFF) key.label.uppercase() else key.label
            canvas.drawRect(left + gap, top + gap, right - gap, top + rowHeight - gap, paint)
            canvas.drawText(text, (left + right) / 2, top + rowHeight / 2 + textOffset, textPaint)
        }
    }
}
