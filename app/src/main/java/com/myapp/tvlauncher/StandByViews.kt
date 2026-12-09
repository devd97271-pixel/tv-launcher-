package com.myapp.tvlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

// analogue clock with minute ticks, numbers 1-12 and an orange second hand
class WidgetClockView(ctx: Context) : View(ctx) {
    var accent: Int = Color.rgb(255, 159, 10)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 1000)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(tick)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(tick)
    }

    private fun hand(c: Canvas, cx: Float, cy: Float, deg: Float, len: Float, tail: Float, w: Float, col: Int) {
        val a = Math.toRadians(deg.toDouble())
        val sn = sin(a).toFloat()
        val cs = cos(a).toFloat()
        p.style = Paint.Style.STROKE
        p.strokeWidth = w
        p.color = col
        c.drawLine(cx - sn * tail, cy + cs * tail, cx + sn * len, cy - cs * len, p)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) * 0.96f
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0)
            val sn = sin(a).toFloat()
            val cs = cos(a).toFloat()
            val big = i % 5 == 0
            p.style = Paint.Style.STROKE
            p.color = if (big) Color.WHITE else Color.argb(110, 255, 255, 255)
            p.strokeWidth = if (big) r * 0.022f else r * 0.012f
            val inner = if (big) r * 0.90f else r * 0.94f
            canvas.drawLine(cx + sn * inner, cy - cs * inner, cx + sn * r, cy - cs * r, p)
        }
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.textSize = r * 0.17f
        p.color = Color.WHITE
        p.typeface = Typeface.DEFAULT_BOLD
        for (n in 1..12) {
            val a = Math.toRadians(n * 30.0)
            canvas.drawText(
                n.toString(),
                cx + sin(a).toFloat() * r * 0.72f,
                cy - cos(a).toFloat() * r * 0.72f + p.textSize * 0.35f,
                p
            )
        }
        val cal = Calendar.getInstance()
        val hr = cal.get(Calendar.HOUR)
        val mn = cal.get(Calendar.MINUTE)
        val sec = cal.get(Calendar.SECOND)
        hand(canvas, cx, cy, (hr + mn / 60f) * 30f, r * 0.50f, 0f, r * 0.065f, Color.WHITE)
        hand(canvas, cx, cy, (mn + sec / 60f) * 6f, r * 0.78f, 0f, r * 0.045f, Color.WHITE)
        hand(canvas, cx, cy, sec * 6f, r * 0.84f, r * 0.14f, r * 0.014f, accent)
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.02f
        p.color = accent
        canvas.drawCircle(cx, cy, r * 0.035f, p)
    }
}

// month calendar, today in a red circle
class CalendarView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val cell = width / 7f
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val first = cal.clone() as Calendar
        first.set(Calendar.DAY_OF_MONTH, 1)
        val offset = first.get(Calendar.DAY_OF_WEEK) - 1
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.LEFT
        p.style = Paint.Style.FILL
        p.color = Color.rgb(255, 69, 58)
        p.textSize = cell * 0.46f
        val month = SimpleDateFormat("MMMM", Locale.getDefault()).format(cal.time).uppercase()
        canvas.drawText(month, cell * 0.1f, cell * 0.55f, p)

        p.textAlign = Paint.Align.CENTER
        p.textSize = cell * 0.36f
        p.color = Color.argb(140, 255, 255, 255)
        val letters = listOf("S", "M", "T", "W", "T", "F", "S")
        for (i in 0 until 7) canvas.drawText(letters[i], cell * (i + 0.5f), cell * 1.45f, p)

        p.textSize = cell * 0.44f
        for (d in 1..days) {
            val idx = offset + d - 1
            val col = idx % 7
            val row = idx / 7
            val cx = cell * (col + 0.5f)
            val cy = cell * (2.25f + row * 0.95f)
            if (d == today) {
                p.color = Color.rgb(255, 59, 48)
                canvas.drawCircle(cx, cy, cell * 0.40f, p)
                p.color = Color.WHITE
            } else {
                p.color = if (col == 0 || col == 6) Color.argb(130, 255, 255, 255) else Color.WHITE
            }
            canvas.drawText(d.toString(), cx, cy + p.textSize * 0.35f, p)
        }
    }
}

// StandBy "Two Widgets": analogue clock on the left, calendar on the right
object TwoWidgets {
    fun build(ctx: Context, scale: Float, accent: Int): View {
        val d = ctx.resources.displayMetrics.density
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        val clock = WidgetClockView(ctx)
        clock.accent = accent
        val size = (300 * d * scale).toInt()
        box.addView(clock, LinearLayout.LayoutParams(size, size))
        val cal = CalendarView(ctx)
        val lp = LinearLayout.LayoutParams(size, (size * 1.12f).toInt())
        lp.marginStart = (70 * d * scale).toInt()
        box.addView(cal, lp)
        return box
    }
}
