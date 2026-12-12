package com.flexkey.keyboard.gesture

import kotlin.math.abs
import kotlin.math.sign

/** Output of [GestureEngine]. The view/service apply these; the engine never touches Android. */
sealed interface GestureEvent<out K> {
    /** A pointer went down on [key] (null = no key): highlight it. */
    data class Press<K>(val pointerId: Int, val key: K?) : GestureEvent<K>
    /** Clear the highlight for this pointer. */
    data class Release(val pointerId: Int) : GestureEvent<Nothing>
    /** Tap completed on release: type [key]. */
    data class Type<K>(val key: K) : GestureEvent<K>
    /** A pointer crossed the slop and became a cursor drag (its key is cancelled). */
    data object CursorStart : GestureEvent<Nothing>
    /** Move the cursor: dx positive = right, negative = left; dy positive = down, negative = up. Both are step counts. */
    data class CursorMove(val dx: Int, val dy: Int) : GestureEvent<Nothing>
    data object CursorEnd : GestureEvent<Nothing>
    /** The pointer held still on a key with a popup: show it. The view tracks the finger from here. */
    data class PopupStart<K>(val pointerId: Int, val key: K) : GestureEvent<K>
    /** The finger lifted while the popup was open: the view commits the item under the finger. */
    data class PopupEnd<K>(val pointerId: Int, val key: K) : GestureEvent<K>
    /** A pointer on a swipe-left key (bksp) moved left past the slop: swipe-delete begins. */
    data class SwipeStart(val pointerId: Int) : GestureEvent<Nothing>
    /** How far left of the touch-down point the finger is, in px (0 = back at the start). */
    data class SwipeMove(val pointerId: Int, val distance: Float) : GestureEvent<Nothing>
    /** Finger lifted: apply the swipe. */
    data class SwipeEnd(val pointerId: Int) : GestureEvent<Nothing>
    /** The touch was cancelled: discard the swipe. */
    data class SwipeCancel(val pointerId: Int) : GestureEvent<Nothing>
}

/**
 * Per-pointer state machine: PENDING -> TYPE (up) | CURSOR (moved past slop) | POPUP
 * (the view calls [holdElapsed] after the hold delay and the key has a popup).
 * In POPUP the engine ignores movement; the view picks the item and commits it on [PopupEnd].
 *
 * Cursor feel:
 * - Motion accumulates fractionally (no lost sub-step movement).
 * - Horizontal motion absorbs vertical drift and vice versa, so a slightly slanted drag
 *   doesn't change line (vertical needs a slope > ~27°).
 * - Fast horizontal drags are accelerated (1x .. [maxAccel]x).
 * - [edgeTick] repeats moves while a cursor finger rests in the left/right edge zone.
 *
 * @param stepPx horizontal distance per cursor step; vertical steps are 2 x stepPx.
 * @param slopFraction slop as a fraction of the pressed key's width.
 * @param edgePx width of the auto-repeat zone at each side of [viewWidth].
 */
class GestureEngine<K : Any>(
    private val stepPx: Float,
    private val slopFraction: Float = 0.5f,
    private val edgePx: Float = 0f,
    private val maxAccel: Float = 4f,
) {
    /** Keyboard width in px, for the edge zones. 0 = edge repeat off. */
    var viewWidth = 0f

    private class Pointer<K>(
        val key: K?, val x0: Float, val y0: Float, val slop: Float, t: Long, val hasPopup: Boolean,
        val swipeLeft: Boolean,
    ) {
        var cursor = false
        var swiping = false
        var popup = false
        var startX = 0f // x when cursor mode began
        var lastX = x0
        var lastY = y0
        var lastT = t
        var accX = 0f // in steps
        var accY = 0f // in vertical steps (2 x stepPx)
        var speed = 0f // smoothed horizontal speed, px/ms
    }

    private val pointers = HashMap<Int, Pointer<K>>()

    /** True while any pointer is dragging the cursor. */
    val cursorActive get() = pointers.values.any { it.cursor }

    fun down(
        id: Int, x: Float, y: Float, key: K?, keyWidth: Float, t: Long, hasPopup: Boolean = false,
        swipeLeft: Boolean = false,
    ): List<GestureEvent<K>> {
        pointers[id] = Pointer(key, x, y, keyWidth * slopFraction, t, hasPopup, swipeLeft)
        return listOf(GestureEvent.Press(id, key))
    }

    /** The hold delay passed. Opens the popup if the pointer is still a pending press on a popup key. */
    fun holdElapsed(id: Int): List<GestureEvent<K>> {
        val p = pointers[id] ?: return emptyList()
        val key = p.key
        if (p.cursor || p.popup || !p.hasPopup || key == null) return emptyList()
        p.popup = true
        return listOf(GestureEvent.PopupStart(id, key))
    }

    fun move(id: Int, x: Float, y: Float, t: Long): List<GestureEvent<K>> {
        val p = pointers[id] ?: return emptyList()
        if (p.popup) return emptyList()
        if (p.swiping) return listOf(GestureEvent.SwipeMove(id, maxOf(0f, p.x0 - x)))
        if (!p.cursor) {
            val dx = x - p.x0
            val dy = y - p.y0
            if (dx * dx + dy * dy <= p.slop * p.slop) return emptyList()
            // A mostly-leftward move on a swipe-left key (bksp) is swipe-delete, not a cursor drag.
            if (p.swipeLeft && dx < 0 && -dx >= abs(dy)) {
                p.swiping = true
                return listOf(
                    GestureEvent.Release(id),
                    GestureEvent.SwipeStart(id),
                    GestureEvent.SwipeMove(id, -dx),
                )
            }
            p.cursor = true
            p.startX = x
            p.lastX = x
            p.lastY = y
            p.lastT = t
            return listOf(GestureEvent.Release(id), GestureEvent.CursorStart)
        }
        val ddx = x - p.lastX
        val ddy = y - p.lastY
        val dt = t - p.lastT
        p.lastX = x
        p.lastY = y
        p.lastT = t
        if (dt > 0) p.speed = 0.6f * p.speed + 0.4f * (abs(ddx) / dt)

        val sx = ddx / stepPx // raw horizontal steps
        val sy = ddy / (2 * stepPx) // raw vertical steps
        p.accX = absorb(p.accX, abs(sy) * 0.5f) + sx * accel(p.speed)
        p.accY = absorb(p.accY, abs(sx) * 0.25f) + sy
        return emit(p)
    }

    /** Called periodically by the view; moves cursors resting in an edge zone one step outward. */
    fun edgeTick(): List<GestureEvent<K>> {
        if (viewWidth <= 0f || edgePx <= 0f) return emptyList()
        var dx = 0
        for (p in pointers.values) {
            if (!p.cursor) continue
            // Only repeat toward the edge the finger actually moved to.
            if (p.lastX < edgePx && p.lastX < p.startX) dx--
            else if (p.lastX > viewWidth - edgePx && p.lastX > p.startX) dx++
        }
        return if (dx == 0) emptyList() else listOf(GestureEvent.CursorMove(dx, 0))
    }

    fun up(id: Int): List<GestureEvent<K>> {
        val p = pointers.remove(id) ?: return emptyList()
        if (p.popup) return listOf(GestureEvent.PopupEnd(id, p.key!!), GestureEvent.Release(id))
        if (p.swiping) return listOf(GestureEvent.SwipeEnd(id))
        return if (p.cursor) listOf(GestureEvent.CursorEnd)
        else buildList {
            add(GestureEvent.Release(id))
            p.key?.let { add(GestureEvent.Type(it)) }
        }
    }

    fun cancel(id: Int): List<GestureEvent<K>> {
        val p = pointers.remove(id) ?: return emptyList()
        if (p.swiping) return listOf(GestureEvent.SwipeCancel(id))
        return if (p.cursor) listOf(GestureEvent.CursorEnd) else listOf(GestureEvent.Release(id))
    }

    private fun emit(p: Pointer<K>): List<GestureEvent<K>> {
        val dx = p.accX.toInt() // truncates toward zero
        val dy = p.accY.toInt()
        if (dx == 0 && dy == 0) return emptyList()
        p.accX -= dx
        p.accY -= dy
        return listOf(GestureEvent.CursorMove(dx, dy))
    }

    /** Moves [acc] toward 0 by [amount], without crossing 0. */
    private fun absorb(acc: Float, amount: Float): Float =
        if (abs(acc) <= amount) 0f else acc - sign(acc) * amount

    /** 1x below [ACCEL_SLOW] steps/ms, ramps linearly to [maxAccel] at [ACCEL_FAST]. */
    private fun accel(speedPx: Float): Float {
        val v = speedPx / stepPx
        val f = ((v - ACCEL_SLOW) / (ACCEL_FAST - ACCEL_SLOW)).coerceIn(0f, 1f)
        return 1f + (maxAccel - 1f) * f
    }

    private companion object {
        // With an 18dp step: ~0.3 dp/ms and ~1.5 dp/ms.
        const val ACCEL_SLOW = 0.017f
        const val ACCEL_FAST = 0.083f
    }
}
