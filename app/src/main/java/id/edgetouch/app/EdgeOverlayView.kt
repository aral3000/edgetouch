package id.edgetouch.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

class EdgeOverlayView(
    context: Context,
    private val onExpandRequested: () -> Unit,
    private val onCollapseRequested: () -> Unit,
    private val onActionSelected: (Int) -> Unit
) : View(context) {

    companion object {
        const val ACTION_COUNT = 5
        private const val AUTO_COLLAPSE_MS = 4000L
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    fun dpInt(v: Float): Int = (v * density).roundToInt()

    val handleWindowWidthPx: Int = dpInt(16f)
    val handleWindowHeightPx: Int = dpInt(80f)
    val stripWindowWidthPx: Int = dpInt(48f)
    val stripWindowHeightPx: Int = dpInt(252f) // 6dp + 5*48dp + 6dp

    private var side: Int = 1
    private var opacityPercent: Int = 45
    private var expanded: Boolean = false
    private var pressedSlot: Int = -1

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFF4F4F5.toInt()
        strokeWidth = dp(1.8f)
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x1AFFFFFF
        strokeWidth = dp(1f)
    }
    private val tempRect = RectF()
    private val tempPath = Path()

    private val autoCollapseTask = Runnable {
        if (expanded) {
            onCollapseRequested()
        }
    }

    fun applyState(cfg: ConfigSnapshot) {
        val wasExpanded = expanded
        side = cfg.side
        opacityPercent = cfg.opacityPercent
        expanded = cfg.isExpanded
        pressedSlot = -1

        if (expanded && !wasExpanded) {
            scheduleAutoCollapse()
        } else if (!expanded) {
            removeCallbacks(autoCollapseTask)
        }
        invalidate()
    }

    private fun scheduleAutoCollapse() {
        removeCallbacks(autoCollapseTask)
        postDelayed(autoCollapseTask, AUTO_COLLAPSE_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(autoCollapseTask)
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (expanded) onCollapseRequested()
            return true
        }

        if (!expanded) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> return true
                MotionEvent.ACTION_UP -> {
                    if (event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onExpandRequested()
                    }
                    return true
                }
            }
            return false
        }

        val slot = slotAt(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                scheduleAutoCollapse()
                if (pressedSlot != slot) {
                    pressedSlot = slot
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val chosen = slot
                pressedSlot = -1
                invalidate()
                if (chosen in 0 until ACTION_COUNT) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onActionSelected(chosen)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedSlot = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun slotAt(x: Float, y: Float): Int {
        if (x < 0f || x > width) return -1
        val pad = dp(6f)
        val slotH = dp(48f)
        val relY = y - pad
        if (relY < 0f || relY >= slotH * ACTION_COUNT) return -1
        return (relY / slotH).toInt().coerceIn(0, ACTION_COUNT - 1)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!expanded) {
            drawIdleHandle(canvas)
        } else {
            drawExpandedStrip(canvas)
        }
    }

    private fun drawIdleHandle(canvas: Canvas) {
        val barW = dp(5f)
        val barH = dp(68f)
        val top = (height - barH) * 0.5f
        val left = if (side == 0) 0f else width - barW
        val right = left + barW
        val radius = dp(4f)

        val alphaFill = ((opacityPercent * 220) / 100).coerceIn(30, 220)
        val alphaBorder = ((opacityPercent * 140) / 100).coerceIn(25, 140)

        tempRect.set(left, top, right, top + barH)
        fillPaint.color = (alphaFill shl 24) or 0x18181B
        canvas.drawRoundRect(tempRect, radius, radius, fillPaint)

        strokePaint.color = (alphaBorder shl 24) or 0xFFFFFF
        strokePaint.strokeWidth = dp(1f)
        canvas.drawRoundRect(tempRect, radius, radius, strokePaint)
    }

    private fun drawExpandedStrip(canvas: Canvas) {
        val inset = dp(3f)
        val left = if (side == 0) inset else 0f
        val right = if (side == 0) width.toFloat() else width - inset
        val radius = dp(12f)

        tempRect.set(left, dp(1f), right, height - dp(1f))
        fillPaint.color = 0xEB18181B.toInt()
        canvas.drawRoundRect(tempRect, radius, radius, fillPaint)

        strokePaint.color = 0x2EFFFFFF
        strokePaint.strokeWidth = dp(1f)
        canvas.drawRoundRect(tempRect, radius, radius, strokePaint)

        val padTop = dp(6f)
        val slotH = dp(48f)
        val cx = (left + right) * 0.5f

        for (i in 0 until ACTION_COUNT) {
            val slotTop = padTop + i * slotH
            val cy = slotTop + slotH * 0.5f

            if (i == pressedSlot) {
                tempRect.set(left + dp(4f), slotTop + dp(4f), right - dp(4f), slotTop + slotH - dp(4f))
                fillPaint.color = 0x2EFFFFFF
                canvas.drawRoundRect(tempRect, dp(8f), dp(8f), fillPaint)
            }

            if (i > 0) {
                canvas.drawLine(left + dp(10f), slotTop, right - dp(10f), slotTop, dividerPaint)
            }

            drawActionIcon(canvas, i, cx, cy)
        }
    }

    private fun drawActionIcon(canvas: Canvas, actionId: Int, cx: Float, cy: Float) {
        when (actionId) {
            0 -> { // Lock Screen
                val bw = dp(14f)
                val bh = dp(11f)
                val bodyTop = cy - dp(1f)
                tempRect.set(cx - bw / 2f, bodyTop, cx + bw / 2f, bodyTop + bh)
                canvas.drawRoundRect(tempRect, dp(2.5f), dp(2.5f), iconPaint)

                val shackleR = dp(4f)
                tempPath.reset()
                tempPath.moveTo(cx - shackleR, bodyTop)
                tempPath.lineTo(cx - shackleR, bodyTop - dp(3f))
                tempRect.set(cx - shackleR, bodyTop - dp(7f), cx + shackleR, bodyTop + dp(1f))
                tempPath.arcTo(tempRect, 180f, 180f, false)
                tempPath.lineTo(cx + shackleR, bodyTop)
                canvas.drawPath(tempPath, iconPaint)
            }
            1 -> { // Screenshot
                val r = dp(8f)
                val c = dp(4f)
                // Top-left
                canvas.drawLine(cx - r, cy - r, cx - r + c, cy - r, iconPaint)
                canvas.drawLine(cx - r, cy - r, cx - r, cy - r + c, iconPaint)
                // Top-right
                canvas.drawLine(cx + r - c, cy - r, cx + r, cy - r, iconPaint)
                canvas.drawLine(cx + r, cy - r, cx + r, cy - r + c, iconPaint)
                // Bottom-left
                canvas.drawLine(cx - r, cy + r - c, cx - r, cy + r, iconPaint)
                canvas.drawLine(cx - r, cy + r, cx - r + c, cy + r, iconPaint)
                // Bottom-right
                canvas.drawLine(cx + r - c, cy + r, cx + r, cy + r, iconPaint)
                canvas.drawLine(cx + r, cy + r - c, cx + r, cy + r, iconPaint)
                canvas.drawCircle(cx, cy, dp(2f), iconPaint)
            }
            2, 3 -> { // Volume Up / Down
                val sx = cx - dp(7f)
                tempPath.reset()
                tempPath.moveTo(sx, cy - dp(3f))
                tempPath.lineTo(sx + dp(3.5f), cy - dp(3f))
                tempPath.lineTo(sx + dp(7.5f), cy - dp(6.5f))
                tempPath.lineTo(sx + dp(7.5f), cy + dp(6.5f))
                tempPath.lineTo(sx + dp(3.5f), cy + dp(3f))
                tempPath.lineTo(sx, cy + dp(3f))
                tempPath.close()
                canvas.drawPath(tempPath, iconPaint)

                val px = cx + dp(5f)
                val arm = dp(3f)
                canvas.drawLine(px - arm, cy, px + arm, cy, iconPaint)
                if (actionId == 2) {
                    canvas.drawLine(px, cy - arm, px, cy + arm, iconPaint)
                }
            }
            4 -> { // Power Dialog
                val r = dp(7.5f)
                tempRect.set(cx - r, cy - r + dp(1f), cx + r, cy + r + dp(1f))
                canvas.drawArc(tempRect, -55f, 290f, false, iconPaint)
                canvas.drawLine(cx, cy - r - dp(1f), cx, cy - dp(1f), iconPaint)
            }
        }
    }
}
