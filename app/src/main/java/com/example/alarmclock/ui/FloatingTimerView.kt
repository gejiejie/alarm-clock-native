package com.example.alarmclock.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.DangerColor
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.util.TimerEngine
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * 悬浮在别的应用上的那个小圆窗：半透明底 + 一圈剩余进度 + 中间等宽数字。
 *
 * 用原生 Canvas 画而不是 Compose：窗口很小、刷新很频，而且 Service 里跑 Compose
 * 还要自己补 LifecycleOwner / SavedStateRegistryOwner，得不偿失。
 */
class FloatingTimerView(context: Context) : View(context) {

    var onClick: (() -> Unit)? = null
    var onPositionChanged: ((x: Int, y: Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val sizePx = (SIZE_DP * density).toInt()

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB30D1117.toInt()          // 70% 不透明：能透出底下的界面，又不影响读数
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x3300D4AA
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
        color = 0xFF21262D.toInt()
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
        color = AccentColor.toArgbInt()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        color = TextPrimaryColor.toArgbInt()
        letterSpacing = -0.02f
    }
    private val arcRect = RectF()

    private var label = "--:--"
    /** 第二行（秒）。只有「时:分」+「秒」拆开显示时才有值，一行放得下就是 null。 */
    private var subLabel: String? = null
    /** 最后一分钟只显示秒：字号放大，时分都不占位 */
    private var secondsOnly = false
    private var progress = 1f
    private var accent = AccentColor.toArgbInt()
    private var textColor = TextPrimaryColor.toArgbInt()
    private var subColor = AccentColor.toArgbInt()

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private var moved = false

    val windowSizePx: Int get() = sizePx

    init {
        isClickable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    /** 每帧/每秒由 Service 调一次：运行中刷新快一点，空闲时只当时钟。 */
    fun render(state: TimerEngine.State, now: Long) {
        // 只有「正在走」的时候才显示倒计时；待机、暂停、已结束都显示实时时刻
        val clockMode = !state.running
        when {
            clockMode -> {
                // 没有在跑的时候当个半透明小挂钟用：上行时:分（大），下行秒（强调色）
                val time = java.util.Calendar.getInstance().apply { timeInMillis = now }
                label = String.format(
                    Locale.US,
                    "%02d:%02d",
                    time.get(java.util.Calendar.HOUR_OF_DAY),
                    time.get(java.util.Calendar.MINUTE)
                )
                subLabel = String.format(Locale.US, "%02d", time.get(java.util.Calendar.SECOND))
                secondsOnly = false
                progress = 1f
                accent = AccentColor.copy(alpha = 0.45f).toArgbInt()
                textColor = TextPrimaryColor.copy(alpha = 0.85f).toArgbInt()
                subColor = AccentColor.copy(alpha = 0.8f).toArgbInt()
            }

            else -> {
                // 一小时以内是「分:秒」一行；超过一小时拆成「时:分」+「秒」，秒单独一行更醒目
                val totalSeconds = (state.remainingMs + 999L) / 1000L
                val hours = totalSeconds / 3600
                val minutes = (totalSeconds % 3600) / 60
                val seconds = totalSeconds % 60
                when {
                    hours > 0 -> {
                        label = String.format(Locale.US, "%d:%02d", hours, minutes)
                        subLabel = String.format(Locale.US, "%02d", seconds)
                        secondsOnly = false
                    }

                    // 最后一分钟：时分清空，只留一个大的秒数，剩 10 秒变红示警
                    totalSeconds < 60L -> {
                        label = seconds.toString()
                        subLabel = null
                        secondsOnly = true
                    }

                    else -> {
                        label = String.format(Locale.US, "%02d:%02d", minutes, seconds)
                        subLabel = null
                        secondsOnly = false
                    }
                }
                progress = state.fraction
                val urgent = state.remainingMs <= 10_000L
                accent = if (urgent) DangerColor.toArgbInt() else AccentColor.toArgbInt()
                textColor = if (urgent) DangerColor.toArgbInt() else TextPrimaryColor.toArgbInt()
                subColor = if (urgent) DangerColor.toArgbInt() else AccentColor.toArgbInt()
            }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val stroke = 2.5f * density
        val ringRadius = min(width, height) / 2f - stroke / 2f - 3f * density

        canvas.drawCircle(cx, cy, min(width, height) / 2f - 1f * density, backgroundPaint)
        canvas.drawCircle(cx, cy, min(width, height) / 2f - 1f * density, borderPaint)

        arcRect.set(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius)
        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        val sweep = 360f * progress.coerceIn(0f, 1f)
        if (sweep > 0.5f) {
            progressPaint.color = accent
            canvas.drawArc(arcRect, -90f, sweep, false, progressPaint)
        }

        // 上：一行放得下就一行居中；放不下（时:分 + 秒）就拆两行，秒单独在下面
        val maxTextWidth = ringRadius * 2f - 8f * density
        val sub = subLabel
        if (sub == null) {
            textPaint.color = textColor
            // 只显示秒的时候空间都归它，字号放大才看得清
            val preferred = if (secondsOnly) 25f * density else 15f * density
            val size = fitTextSize(label, preferred, maxTextWidth)
            textPaint.textSize = size
            val metrics = textPaint.fontMetrics
            canvas.drawText(label, cx, cy - (metrics.ascent + metrics.descent) / 2f, textPaint)
        } else {
            val mainSize = fitTextSize(label, 15.5f * density, maxTextWidth)
            val subSize = 11.5f * density

            textPaint.textSize = mainSize
            val m1 = textPaint.fontMetrics
            textPaint.textSize = subSize
            val m2 = textPaint.fontMetrics

            val h1 = m1.descent - m1.ascent
            val h2 = m2.descent - m2.ascent
            val gap = 1.5f * density
            val top = cy - (h1 + gap + h2) / 2f

            textPaint.textSize = mainSize
            textPaint.color = textColor
            canvas.drawText(label, cx, top - m1.ascent, textPaint)

            textPaint.textSize = subSize
            textPaint.color = subColor
            canvas.drawText(sub, cx, top + h1 + gap - m2.ascent, textPaint)
        }
    }

    /** 按可用宽度把字号往里收，避免数字顶到圆环上；下限 8dp。 */
    private fun fitTextSize(text: String, preferred: Float, maxWidth: Float): Float {
        textPaint.textSize = preferred
        val measured = textPaint.measureText(text)
        return if (measured <= maxWidth) {
            preferred
        } else {
            (preferred * maxWidth / measured).coerceAtLeast(8f * density)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val params = layoutParams as? android.view.WindowManager.LayoutParams
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params?.x ?: 0
                startY = params?.y ?: 0
                dragging = params != null
                moved = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                if (!moved && (abs(dx) > 8 * density || abs(dy) > 8 * density)) moved = true
                if (moved) {
                    val metrics = resources.displayMetrics
                    params?.let {
                        it.x = (startX + dx).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
                        it.y = (startY + dy).coerceIn(0, (metrics.heightPixels - height).coerceAtLeast(0))
                        runCatching {
                            (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager)
                                .updateViewLayout(this, it)
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                dragging = false
                if (moved) {
                    params?.let { onPositionChanged?.invoke(it.x, it.y) }
                } else {
                    performClick()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        onClick?.invoke()
        return true
    }

    companion object {
        const val SIZE_DP = 66
    }
}

private fun Color.toArgbInt(): Int = toArgb()
