package dev.davidcevallos.tvremote.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import dev.davidcevallos.tvremote.core.Keys
import dev.davidcevallos.tvremote.core.Remote
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Clickpad estilo Siri Remote con movimiento continuo:
 *  - Deslizar → flechas (una por cada [STEP_DP] recorridos).
 *  - Deslizar y mantener el dedo cerca del borde → continúa moviéndose en esa dirección hasta soltar.
 *  - Tocar o mantener un borde (▲ ▼ ◀ ▶) → 1 paso o desplazamiento continuo mientras se mantiene presionado.
 *  - Tocar el centro → OK · mantener el centro → OK largo (menús contextuales / mover tarjetas).
 */
class TouchpadView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onKey: ((code: Int, direction: Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val step = STEP_DP * density
    private val edgeBand = EDGE_HOLD_DP * density

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1C1C22.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x22FFFFFF
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val chevron = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55FFFFFF
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val chevronActive = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val touch = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF }
    private val rect = RectF()
    private val path = Path()

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var touchX = 0f
    private var touchY = 0f
    private var moved = false
    private var longPressed = false
    private var touching = false

    private var repeatingKey: Int? = null
    private var repeatTicks = 0
    private var pendingBorderKey: Int? = null
    private var lastSwipeKey: Int? = null

    private val centerLongPress = Runnable {
        if (!moved && repeatingKey == null) {
            longPressed = true
            fire(Keys.DPAD_CENTER, Remote.START_LONG)
        }
    }

    private val startBorderRepeat = Runnable {
        val key = pendingBorderKey ?: return@Runnable
        if (!moved && !longPressed) {
            beginRepeat(key)
        }
    }

    private val startEdgeHoldRepeat = Runnable {
        val key = lastSwipeKey ?: return@Runnable
        if (touching && !longPressed && repeatingKey == null && isNearEdgeFor(touchX, touchY, key)) {
            beginRepeat(key)
        }
    }

    private val repeatTick = object : Runnable {
        override fun run() {
            val key = repeatingKey ?: return
            if (!touching) {
                stopRepeat()
                return
            }
            repeatTicks++
            fire(key, Remote.SHORT, subtle = true)
            val delay = if (repeatTicks >= FAST_AFTER_TICKS) REPEAT_FAST_MS else REPEAT_INITIAL_MS
            postDelayed(this, delay)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val r = 28 * density
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, r, r, bg)
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, centerRadius(), ring)

        val e = 26 * density
        val c = 7 * density
        drawChevron(canvas, cx, e, 0f, -1f, c, repeatingKey == Keys.DPAD_UP)
        drawChevron(canvas, cx, height - e, 0f, 1f, c, repeatingKey == Keys.DPAD_DOWN)
        drawChevron(canvas, e, cy, -1f, 0f, c, repeatingKey == Keys.DPAD_LEFT)
        drawChevron(canvas, width - e, cy, 1f, 0f, c, repeatingKey == Keys.DPAD_RIGHT)

        if (touching) canvas.drawCircle(touchX, touchY, 34 * density, touch)
    }

    private fun drawChevron(canvas: Canvas, x: Float, y: Float, dx: Float, dy: Float, s: Float, active: Boolean) {
        path.reset()
        if (dx == 0f) {
            path.moveTo(x - s, y - dy * s / 2)
            path.lineTo(x, y + dy * s / 2)
            path.lineTo(x + s, y - dy * s / 2)
        } else {
            path.moveTo(x - dx * s / 2, y - s)
            path.lineTo(x + dx * s / 2, y)
            path.lineTo(x - dx * s / 2, y + s)
        }
        canvas.drawPath(path, if (active) chevronActive else chevron)
    }

    private fun centerRadius() = min(width, height) * 0.24f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelTimers()
                downX = e.x
                downY = e.y
                lastX = e.x
                lastY = e.y
                touchX = e.x
                touchY = e.y
                moved = false
                longPressed = false
                touching = true
                lastSwipeKey = null
                repeatingKey = null
                repeatTicks = 0

                val borderKey = borderDirection(e.x, e.y)
                pendingBorderKey = borderKey
                if (borderKey == null) {
                    postDelayed(centerLongPress, LONG_PRESS_MS)
                } else {
                    postDelayed(startBorderRepeat, BORDER_HOLD_MS)
                }
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                touchX = e.x
                touchY = e.y

                // Si ya estamos en repetición continua, permitir cambiar de dirección deslizando a otro borde
                if (repeatingKey != null) {
                    val newDir = borderDirection(e.x, e.y)
                    if (newDir != null && newDir != repeatingKey) {
                        repeatingKey = newDir
                        repeatTicks = 0
                    } else if (newDir == null) {
                        stopRepeat()
                    }
                    invalidate()
                    return true
                }

                val dx = e.x - lastX
                val dy = e.y - lastY
                if (!longPressed && (abs(dx) >= step || abs(dy) >= step)) {
                    moved = true
                    cancelTimers()
                    val swipeKey = if (abs(dx) > abs(dy)) {
                        if (dx > 0) Keys.DPAD_RIGHT else Keys.DPAD_LEFT
                    } else {
                        if (dy > 0) Keys.DPAD_DOWN else Keys.DPAD_UP
                    }
                    lastSwipeKey = swipeKey
                    fire(swipeKey, Remote.SHORT)
                    lastX = e.x
                    lastY = e.y
                    if (isNearEdgeFor(e.x, e.y, swipeKey)) {
                        postDelayed(startEdgeHoldRepeat, EDGE_HOLD_DELAY_MS)
                    }
                } else if (moved) {
                    val key = lastSwipeKey
                    if (key != null && isNearEdgeFor(e.x, e.y, key)) {
                        removeCallbacks(startEdgeHoldRepeat)
                        postDelayed(startEdgeHoldRepeat, EDGE_HOLD_DELAY_MS)
                    } else {
                        removeCallbacks(startEdgeHoldRepeat)
                    }
                } else if (hypot(e.x - downX, e.y - downY) > step / 3) {
                    removeCallbacks(centerLongPress)
                    removeCallbacks(startBorderRepeat)
                }
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                val wasRepeating = repeatingKey != null
                cancelTimers()
                stopRepeat()
                touching = false
                when {
                    longPressed -> fire(Keys.DPAD_CENTER, Remote.END_LONG)
                    !moved && !wasRepeating -> tap(e.x, e.y)
                }
                invalidate()
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelTimers()
                stopRepeat()
                if (longPressed) fire(Keys.DPAD_CENTER, Remote.END_LONG)
                touching = false
                invalidate()
            }
        }
        return true
    }

    private fun beginRepeat(key: Int) {
        repeatingKey = key
        repeatTicks = 0
        fire(key, Remote.SHORT)
        removeCallbacks(repeatTick)
        postDelayed(repeatTick, REPEAT_INITIAL_MS)
        invalidate()
    }

    private fun stopRepeat() {
        repeatingKey = null
        repeatTicks = 0
        removeCallbacks(repeatTick)
    }

    private fun cancelTimers() {
        removeCallbacks(centerLongPress)
        removeCallbacks(startBorderRepeat)
        removeCallbacks(startEdgeHoldRepeat)
    }

    private fun tap(x: Float, y: Float) {
        val key = borderDirection(x, y) ?: Keys.DPAD_CENTER
        fire(key, Remote.SHORT)
    }

    /** Devuelve la dirección del borde o null si el punto cae dentro del círculo central (OK). */
    private fun borderDirection(x: Float, y: Float): Int? {
        val dx = x - width / 2f
        val dy = y - height / 2f
        if (hypot(dx, dy) <= centerRadius()) return null
        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
        return when {
            deg in -45.0..45.0 -> Keys.DPAD_RIGHT
            deg in 45.0..135.0 -> Keys.DPAD_DOWN
            deg in -135.0..-45.0 -> Keys.DPAD_UP
            else -> Keys.DPAD_LEFT
        }
    }

    /** Comprueba si el dedo está sostenido cerca del borde correspondiente a [key]. */
    private fun isNearEdgeFor(x: Float, y: Float, key: Int): Boolean = when (key) {
        Keys.DPAD_LEFT -> x <= edgeBand
        Keys.DPAD_RIGHT -> x >= width - edgeBand
        Keys.DPAD_UP -> y <= edgeBand
        Keys.DPAD_DOWN -> y >= height - edgeBand
        else -> false
    }

    private fun fire(code: Int, direction: Int, subtle: Boolean = false) {
        performHapticFeedback(if (subtle) HapticFeedbackConstants.CLOCK_TICK else HapticFeedbackConstants.KEYBOARD_TAP)
        onKey?.invoke(code, direction)
    }

    override fun onDetachedFromWindow() {
        cancelTimers()
        stopRepeat()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val STEP_DP = 44f
        private const val EDGE_HOLD_DP = 40f
        private const val LONG_PRESS_MS = 550L
        private const val BORDER_HOLD_MS = 240L
        private const val EDGE_HOLD_DELAY_MS = 200L
        private const val REPEAT_INITIAL_MS = 115L
        private const val REPEAT_FAST_MS = 75L
        private const val FAST_AFTER_TICKS = 6
    }
}
