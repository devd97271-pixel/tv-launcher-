package com.myapp.tvlauncher

import android.app.Activity
import android.app.Dialog
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.Context
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// min..max temperature bar of one day, drawn inside the week's overall range
class RangeBarView(ctx: Context) : View(ctx) {
    var lo = 0f
    var hi = 1f
    var min = 0f
    var max = 1f
    var nowFrac = -1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = Color.argb(60, 255, 255, 255)
        canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
        val range = maxOf(hi - lo, 1f)
        val x0 = (min - lo) / range * w
        val x1 = maxOf((max - lo) / range * w, x0 + h)
        p.shader = LinearGradient(
            x0, 0f, x1, 0f,
            intArrayOf(Color.rgb(255, 214, 10), Color.rgb(255, 140, 0)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(RectF(x0, 0f, x1, h), r, r, p)
        p.shader = null
        if (nowFrac >= 0f) {
            p.color = Color.WHITE
            canvas.drawCircle(nowFrac.coerceIn(0f, 1f) * (w - h) + r, r, r * 0.9f, p)
        }
    }
}

// big weather panel (opens when the weather pill is tapped)
object WeatherPanel {

    private fun uvText(uv: Int): String =
        if (uv <= 2) "Low" else if (uv <= 5) "Moderate" else if (uv <= 7) "High" else if (uv <= 10) "Very High" else "Extreme"

    private fun aqiText(a: Int): String =
        if (a < 0) "Unavailable" else if (a <= 50) "Good" else if (a <= 100) "Moderate"
        else if (a <= 150) "Unhealthy for some" else if (a <= 200) "Unhealthy" else if (a <= 300) "Very unhealthy" else "Hazardous"

    private fun windText(k: Int): String =
        if (k < 2) "Calm" else if (k < 12) "Light breeze" else if (k < 20) "Gentle breeze"
        else if (k < 29) "Moderate breeze" else if (k < 39) "Fresh breeze" else "Strong wind"

    private fun humText(h: Int): String = if (h < 30) "Dry" else if (h <= 60) "Comfortable" else "Humid"

    fun show(act: Activity, prefs: SharedPreferences, blur: Bitmap?) {
        val data = Weather.cachedData(prefs)
        if (data == null) {
            Toast.makeText(act, "Weather is not loaded yet", Toast.LENGTH_SHORT).show()
            Weather.update(prefs, true) { }
            return
        }

        val d = object : Dialog(act, android.R.style.Theme_Translucent_NoTitleBar) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                (act as? MainActivity)?.userActive()
                if (e.action == KeyEvent.ACTION_DOWN &&
                    (e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }

        val dm = act.resources.displayMetrics
        val density = dm.density
        val sw = maxOf(dm.widthPixels, dm.heightPixels)
        val sh = minOf(dm.widthPixels, dm.heightPixels)
        val s = minOf(sw * 0.90f / (860f * density), sh * 0.90f / (520f * density)).coerceIn(0.5f, 1.7f)
        fun pp(v: Float): Int = (v * density * s).toInt()
        val white = Color.WHITE
        val gray = Color.argb(150, 255, 255, 255)

        fun tv(text: String, size: Float, color: Int, bold: Boolean): TextView {
            val t = TextView(act)
            t.text = text
            t.textSize = size * s
            t.setTextColor(color)
            if (bold) t.typeface = Typeface.DEFAULT_BOLD
            return t
        }

        val root = FrameLayout(act)
        if (blur != null) {
            val bg = ImageView(act)
            bg.scaleType = ImageView.ScaleType.CENTER_CROP
            bg.setImageBitmap(blur)
            root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        }
        val dim = View(act)
        dim.setBackgroundColor(Color.argb(if (blur != null) 150 else 235, 6, 8, 14))
        root.addView(dim, FrameLayout.LayoutParams(-1, -1))
        root.setOnClickListener { d.dismiss() }

        val card = LinearLayout(act)
        card.orientation = LinearLayout.HORIZONTAL
        card.setPadding(pp(24f), pp(20f), pp(24f), pp(18f))
        val cb = GradientDrawable()
        cb.cornerRadius = pp(34f).toFloat()
        cb.setColor(Color.argb(120, 34, 36, 44))
        cb.setStroke(maxOf(1, pp(1f)), Color.argb(80, 255, 255, 255))
        card.background = cb
        card.isClickable = true

        // ---------------- left column
        val left = LinearLayout(act)
        left.orientation = LinearLayout.VERTICAL

        val city = tv(if (data.city.isEmpty()) "Weather" else data.city, 18f, white, true)
        city.gravity = Gravity.CENTER_HORIZONTAL
        left.addView(city, LinearLayout.LayoutParams(-1, -2))
        val big = tv(data.temp.toString() + "\u00B0", 64f, white, false)
        big.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        big.gravity = Gravity.CENTER_HORIZONTAL
        left.addView(big, LinearLayout.LayoutParams(-1, -2))
        val cond = tv(Weather.describe(data.code), 17f, white, false)
        cond.gravity = Gravity.CENTER_HORIZONTAL
        left.addView(cond, LinearLayout.LayoutParams(-1, -2))
        val hl = tv("H:" + data.high + "\u00B0  L:" + data.low + "\u00B0", 14f, white, false)
        hl.gravity = Gravity.CENTER_HORIZONTAL
        left.addView(hl, LinearLayout.LayoutParams(-1, -2))

        val l1 = tv("HOURLY FORECAST", 11f, gray, true)
        val l1p = LinearLayout.LayoutParams(-1, -2)
        l1p.topMargin = pp(14f)
        left.addView(l1, l1p)
        val hrow = LinearLayout(act)
        hrow.orientation = LinearLayout.HORIZONTAL
        for (h in data.hours) {
            val c = LinearLayout(act)
            c.orientation = LinearLayout.VERTICAL
            c.gravity = Gravity.CENTER_HORIZONTAL
            c.addView(tv(h.label, 12f, gray, false))
            val ic = WeatherIconView(act)
            ic.kind = h.kind
            val ip = LinearLayout.LayoutParams(pp(26f), pp(26f))
            ip.topMargin = pp(6f)
            ip.bottomMargin = pp(6f)
            c.addView(ic, ip)
            c.addView(tv(h.temp.toString() + "\u00B0", 14f, white, true))
            hrow.addView(c, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val hp = LinearLayout.LayoutParams(-1, -2)
        hp.topMargin = pp(6f)
        left.addView(hrow, hp)

        val l2 = tv("5-DAY FORECAST", 11f, gray, true)
        val l2p = LinearLayout.LayoutParams(-1, -2)
        l2p.topMargin = pp(12f)
        left.addView(l2, l2p)
        val lo = data.days.minOf { it.min }
        val hi = data.days.maxOf { it.max }
        for ((i, dd) in data.days.withIndex()) {
            val r = LinearLayout(act)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.addView(tv(dd.name, 15f, white, true), LinearLayout.LayoutParams(pp(58f), -2))
            val ic = LinearLayout(act)
            ic.orientation = LinearLayout.VERTICAL
            ic.gravity = Gravity.CENTER_HORIZONTAL
            val wi = WeatherIconView(act)
            wi.kind = dd.kind
            ic.addView(wi, LinearLayout.LayoutParams(pp(22f), pp(22f)))
            if (dd.rain > 0) ic.addView(tv(dd.rain.toString() + "%", 9f, Color.rgb(90, 170, 255), true))
            r.addView(ic, LinearLayout.LayoutParams(pp(46f), -2))
            val mn = tv(dd.min.toString() + "\u00B0", 13f, gray, false)
            mn.gravity = Gravity.END
            r.addView(mn, LinearLayout.LayoutParams(pp(34f), -2))
            val bar = RangeBarView(act)
            bar.lo = lo.toFloat()
            bar.hi = hi.toFloat()
            bar.min = dd.min.toFloat()
            bar.max = dd.max.toFloat()
            bar.nowFrac = if (i == 0) (data.temp - dd.min).toFloat() / maxOf(dd.max - dd.min, 1) else -1f
            val bp = LinearLayout.LayoutParams(0, pp(6f), 1f)
            bp.setMargins(pp(8f), 0, pp(8f), 0)
            r.addView(bar, bp)
            r.addView(tv(dd.max.toString() + "\u00B0", 13f, white, true), LinearLayout.LayoutParams(pp(34f), -2))
            left.addView(r, LinearLayout.LayoutParams(-1, pp(42f)))
        }

        val upd = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(data.updated))
        val foot = tv("Open-Meteo  \u00B7  Updated " + upd, 11f, gray, false)
        foot.gravity = Gravity.CENTER_HORIZONTAL
        val fp = LinearLayout.LayoutParams(-1, -2)
        fp.topMargin = pp(8f)
        left.addView(foot, fp)

        card.addView(left, LinearLayout.LayoutParams(pp(430f), -2))

        // ---------------- right column: 8 info tiles
        fun tile(label: String, value: String, sub: String): LinearLayout {
            val t = LinearLayout(act)
            t.orientation = LinearLayout.VERTICAL
            t.setPadding(pp(14f), pp(10f), pp(10f), pp(10f))
            val bg = GradientDrawable()
            bg.cornerRadius = pp(22f).toFloat()
            bg.setColor(Color.argb(46, 255, 255, 255))
            t.background = bg
            t.addView(tv(label, 10f, gray, true))
            t.addView(tv(value, 26f, white, true))
            t.addView(tv(sub, 12f, Color.argb(190, 255, 255, 255), false))
            return t
        }

        val rise = Weather.minutesOf(data.sunrise)
        val set = Weather.minutesOf(data.sunset)
        val daylight = set - rise
        val now = data.nowMin
        val sunSub = if (now < rise) "Before sunrise"
        else if (now < set) ((set - now) / 60).toString() + " h " + ((set - now) % 60) + " m left"
        else "After sunset"
        val diff = data.feels - data.temp
        val feelsSub = if (diff >= 2) "Warmer than actual" else if (diff <= -2) "Cooler than actual" else "Similar to actual"

        val tiles = listOf(
            tile("FEELS LIKE", data.feels.toString() + "\u00B0", feelsSub),
            tile("UV INDEX", data.uv.toString(), uvText(data.uv)),
            tile("SUNRISE", Weather.clock(data.sunrise), (daylight / 60).toString() + " h " + (daylight % 60) + " m daylight"),
            tile("SUNSET", Weather.clock(data.sunset), sunSub),
            tile("AIR QUALITY", if (data.aqi >= 0) data.aqi.toString() else "--", aqiText(data.aqi)),
            tile("RAIN CHANCE", data.rain6.toString() + "%", "Next 6 hours"),
            tile("HUMIDITY", data.humidity.toString() + "%", humText(data.humidity)),
            tile("WIND", data.wind.toString() + " km/h", windText(data.wind))
        )
        val right = LinearLayout(act)
        right.orientation = LinearLayout.VERTICAL
        for (row in 0 until 4) {
            val rr = LinearLayout(act)
            rr.orientation = LinearLayout.HORIZONTAL
            for (c in 0 until 2) {
                val lp = LinearLayout.LayoutParams(0, -1, 1f)
                lp.setMargins(pp(5f), pp(5f), pp(5f), pp(5f))
                rr.addView(tiles[row * 2 + c], lp)
            }
            right.addView(rr, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val rl = LinearLayout.LayoutParams(pp(330f), -1)
        rl.marginStart = pp(24f)
        card.addView(right, rl)

        root.addView(card, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.alpha = 0f
        d.setContentView(root)
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        d.show()
        root.animate().alpha(1f).setDuration(180).start()

        // fresh data in the background; the panel shows the saved data meanwhile
        Weather.update(prefs, false) { }
    }
}
