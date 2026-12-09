package com.myapp.tvlauncher

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object Profile {
    // same order as the avatars in the setup wizard
    val avatars = listOf(
        "\uD83E\uDD8A", "\uD83D\uDC3C", "\uD83D\uDC2F", "\uD83E\uDD81", "\uD83D\uDC38",
        "\uD83D\uDC28", "\uD83D\uDC19", "\uD83E\uDD84", "\uD83D\uDC36", "\uD83D\uDC31"
    )

    fun avatar(p: SharedPreferences): String =
        avatars[p.getInt("profile_avatar", 0).coerceIn(0, avatars.size - 1)]

    fun name(p: SharedPreferences): String = p.getString("profile_name", "My TV") ?: "My TV"
}

object NetInfo {
    fun wifi(ctx: Context): String {
        return try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wm.isWifiEnabled) {
                "Off"
            } else {
                val ssid = wm.connectionInfo?.ssid?.replace("\"", "") ?: ""
                if (ssid.isEmpty() || ssid == "<unknown ssid>") "On" else ssid
            }
        } catch (e: Exception) {
            ""
        }
    }

    fun bluetooth(ctx: Context): String {
        return try {
            val a = BluetoothAdapter.getDefaultAdapter()
            if (a == null) "" else if (a.isEnabled) "On" else "Off"
        } catch (e: Exception) {
            ""
        }
    }
}

// weather from Open-Meteo (free, no key). Location: typed city, or guessed from the IP address.
object Weather {
    class Hour(val label: String, val temp: Int, val kind: Int)
    class Day(val name: String, val kind: Int, val rain: Int, val min: Int, val max: Int)
    class Data(
        val temp: Int, val code: Int, val day: Boolean, val city: String,
        val feels: Int, val humidity: Int, val wind: Int, val uv: Int, val aqi: Int,
        val sunrise: String, val sunset: String, val rain6: Int,
        val high: Int, val low: Int, val updated: Long, val nowMin: Int,
        val hours: List<Hour>, val days: List<Day>
    )

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var loading = false

    private fun sig(p: SharedPreferences): String =
        (p.getString("weather_mode", "auto") ?: "auto") + "|" +
            (p.getString("weather_city", "") ?: "") + "|" +
            (p.getString("weather_unit", "c") ?: "c")

    private fun httpGet(url: String): String? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.requestMethod = "GET"
            val t = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            t
        } catch (e: Exception) {
            null
        }
    }

    fun describe(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow"
        in 95..99 -> "Storm"
        else -> "Clear"
    }

    // icon kind: 0 sun, 1 moon, 2 partly cloudy, 3 cloud, 4 rain, 5 snow, 6 storm, 7 fog
    fun kind(code: Int, day: Boolean): Int = when (code) {
        0 -> if (day) 0 else 1
        1, 2 -> 2
        3 -> 3
        45, 48 -> 7
        in 51..67, in 80..82 -> 4
        in 71..77, 85, 86 -> 5
        in 95..99 -> 6
        else -> 3
    }

    // "2026-12-09T06:12" -> minutes since midnight
    fun minutesOf(iso: String): Int {
        return try {
            iso.substring(11, 13).toInt() * 60 + iso.substring(14, 16).toInt()
        } catch (e: Exception) {
            0
        }
    }

    fun clock(iso: String): String {
        val m = minutesOf(iso)
        val h = m / 60
        val mm = m % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return h12.toString() + ":" + (if (mm < 10) "0" else "") + mm + (if (h < 12) " AM" else " PM")
    }

    private fun hourLabel(iso: String): String {
        val h = iso.substring(11, 13).toInt()
        val h12 = if (h % 12 == 0) 12 else h % 12
        return h12.toString() + (if (h < 12) "AM" else "PM")
    }

    private fun dayName(date: String): String {
        return try {
            val p = date.split("-")
            val cal = Calendar.getInstance()
            cal.set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt())
            SimpleDateFormat("EEE", Locale.getDefault()).format(cal.time)
        } catch (e: Exception) {
            date
        }
    }

    fun parse(raw: String): Data? {
        try {
            val root = JSONObject(raw)
            val f = root.getJSONObject("f")
            val cur = f.getJSONObject("current")
            val daily = f.getJSONObject("daily")
            val hourly = f.getJSONObject("hourly")
            val nowStr = cur.getString("time")
            val isDay = cur.optInt("is_day", 1) == 1

            val ht = hourly.getJSONArray("time")
            val hT = hourly.getJSONArray("temperature_2m")
            val hC = hourly.getJSONArray("weather_code")
            val hP = hourly.optJSONArray("precipitation_probability")
            val nowHour = nowStr.substring(0, 13)
            var start = 0
            for (i in 0 until ht.length()) {
                if (ht.getString(i).substring(0, 13) >= nowHour) {
                    start = i
                    break
                }
            }
            val hours = ArrayList<Hour>()
            var rain6 = 0
            for (k in 0 until 6) {
                val i = start + k
                if (i >= ht.length()) break
                val t = ht.getString(i)
                val hr = t.substring(11, 13).toInt()
                hours.add(
                    Hour(
                        if (k == 0) "Now" else hourLabel(t),
                        Math.round(hT.getDouble(i)).toInt(),
                        kind(hC.getInt(i), hr in 6..18)
                    )
                )
                if (hP != null && i < hP.length()) rain6 = maxOf(rain6, hP.optInt(i, 0))
            }

            val dt = daily.getJSONArray("time")
            val dC = daily.getJSONArray("weather_code")
            val dMax = daily.getJSONArray("temperature_2m_max")
            val dMin = daily.getJSONArray("temperature_2m_min")
            val dRain = daily.optJSONArray("precipitation_probability_max")
            val days = ArrayList<Day>()
            for (i in 0 until minOf(5, dt.length())) {
                days.add(
                    Day(
                        if (i == 0) "Today" else dayName(dt.getString(i)),
                        kind(dC.getInt(i), true),
                        if (dRain != null) dRain.optInt(i, 0) else 0,
                        Math.round(dMin.getDouble(i)).toInt(),
                        Math.round(dMax.getDouble(i)).toInt()
                    )
                )
            }
            val sunrise = daily.getJSONArray("sunrise").getString(0)
            val sunset = daily.getJSONArray("sunset").getString(0)
            val uvArr = daily.optJSONArray("uv_index_max")
            val uv = if (uvArr != null) Math.round(uvArr.optDouble(0, 0.0)).toInt() else 0
            val temp = cur.getDouble("temperature_2m")
            return Data(
                Math.round(temp).toInt(),
                cur.getInt("weather_code"),
                isDay,
                root.optString("city", ""),
                Math.round(cur.optDouble("apparent_temperature", temp)).toInt(),
                cur.optInt("relative_humidity_2m", 0),
                Math.round(cur.optDouble("wind_speed_10m", 0.0)).toInt(),
                uv,
                root.optInt("aqi", -1),
                sunrise,
                sunset,
                rain6,
                days[0].max,
                days[0].min,
                root.optLong("t", 0L),
                minutesOf(nowStr),
                hours,
                days
            )
        } catch (e: Exception) {
            return null
        }
    }

    fun cachedData(p: SharedPreferences): Data? {
        if (p.getString("weather_sig", "") != sig(p)) return null
        val s = p.getString("weather_raw", null) ?: return null
        return parse(s)
    }

    // onDone gets the cached value at once (if any) and the fresh value later
    fun update(p: SharedPreferences, force: Boolean, onDone: (Data?) -> Unit) {
        val mode = p.getString("weather_mode", "auto") ?: "auto"
        if (mode == "off") {
            onDone(null)
            return
        }
        val c = cachedData(p)
        if (c != null) onDone(c)
        val age = System.currentTimeMillis() - p.getLong("weather_time", 0L)
        if (c != null && !force && age < 30 * 60 * 1000L) return
        if (loading) return
        loading = true
        val city = p.getString("weather_city", "") ?: ""
        val unit = if (p.getString("weather_unit", "c") == "f") "fahrenheit" else "celsius"
        val s = sig(p)
        Thread {
            var raw: String? = null
            try {
                var lat = 0.0
                var lon = 0.0
                var name = ""
                var ok = false
                if (mode == "city" && city.isNotEmpty()) {
                    val g = httpGet(
                        "https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=" +
                            URLEncoder.encode(city, "UTF-8")
                    )
                    if (g != null) {
                        val arr = JSONObject(g).optJSONArray("results")
                        if (arr != null && arr.length() > 0) {
                            val o = arr.getJSONObject(0)
                            lat = o.getDouble("latitude")
                            lon = o.getDouble("longitude")
                            name = o.optString("name", city)
                            ok = true
                        }
                    }
                }
                if (!ok) {
                    val g = httpGet("https://ipwho.is/")
                    if (g != null) {
                        val o = JSONObject(g)
                        if (o.optBoolean("success", true) && o.has("latitude")) {
                            lat = o.getDouble("latitude")
                            lon = o.getDouble("longitude")
                            name = o.optString("city", "")
                            ok = true
                        }
                    }
                }
                if (ok) {
                    val f = httpGet(
                        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,is_day,wind_speed_10m" +
                            "&hourly=temperature_2m,weather_code,precipitation_probability" +
                            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max" +
                            "&temperature_unit=$unit&wind_speed_unit=kmh&timezone=auto&forecast_days=6"
                    )
                    if (f != null) {
                        val o = JSONObject()
                        o.put("f", JSONObject(f))
                        o.put("city", name)
                        o.put("t", System.currentTimeMillis())
                        var aqi = -1
                        val a = httpGet(
                            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi&timezone=auto"
                        )
                        if (a != null) {
                            try {
                                aqi = Math.round(JSONObject(a).getJSONObject("current").getDouble("us_aqi")).toInt()
                            } catch (e: Exception) {
                            }
                        }
                        o.put("aqi", aqi)
                        raw = o.toString()
                    }
                }
            } catch (e: Exception) {
            }
            val r = raw
            handler.post {
                loading = false
                val d = if (r != null) parse(r) else null
                if (r != null && d != null) {
                    p.edit().putString("weather_raw", r).putString("weather_sig", s)
                        .putLong("weather_time", System.currentTimeMillis()).apply()
                    onDone(d)
                }
            }
        }.start()
    }
}

class WeatherIconView(ctx: Context) : View(ctx) {
    var kind = 3
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun cloud(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.FILL
        p.color = col
        c.drawCircle(x + s * 0.30f, y + s * 0.55f, s * 0.22f, p)
        c.drawCircle(x + s * 0.55f, y + s * 0.42f, s * 0.28f, p)
        c.drawCircle(x + s * 0.78f, y + s * 0.58f, s * 0.20f, p)
        c.drawRect(x + s * 0.30f, y + s * 0.55f, x + s * 0.78f, y + s * 0.78f, p)
    }

    private fun sun(c: Canvas, cx: Float, cy: Float, r: Float) {
        p.style = Paint.Style.FILL
        p.color = Color.rgb(255, 204, 0)
        c.drawCircle(cx, cy, r * 0.55f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.14f
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val sn = Math.sin(a).toFloat()
            val cs = Math.cos(a).toFloat()
            c.drawLine(cx + sn * r * 0.75f, cy - cs * r * 0.75f, cx + sn * r, cy - cs * r, p)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        val white = Color.argb(240, 255, 255, 255)
        when (kind) {
            0 -> sun(canvas, s / 2f, s / 2f, s * 0.46f)
            1 -> {
                val a = Path()
                a.addCircle(s * 0.5f, s * 0.5f, s * 0.32f, Path.Direction.CW)
                val b = Path()
                b.addCircle(s * 0.64f, s * 0.42f, s * 0.28f, Path.Direction.CW)
                a.op(b, Path.Op.DIFFERENCE)
                p.style = Paint.Style.FILL
                p.color = white
                canvas.drawPath(a, p)
            }
            2 -> {
                sun(canvas, s * 0.38f, s * 0.36f, s * 0.30f)
                cloud(canvas, s * 0.12f, s * 0.22f, s * 0.88f, white)
            }
            3 -> cloud(canvas, s * 0.04f, s * 0.12f, s * 0.92f, white)
            4 -> {
                cloud(canvas, s * 0.04f, 0f, s * 0.92f, Color.argb(235, 220, 226, 235))
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.07f
                p.strokeCap = Paint.Cap.ROUND
                p.color = Color.rgb(90, 170, 255)
                for (i in 0 until 3) {
                    val x = s * (0.30f + i * 0.2f)
                    canvas.drawLine(x, s * 0.70f, x - s * 0.06f, s * 0.90f, p)
                }
            }
            5 -> {
                cloud(canvas, s * 0.04f, 0f, s * 0.92f, Color.argb(235, 220, 226, 235))
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                for (i in 0 until 3) canvas.drawCircle(s * (0.30f + i * 0.2f), s * 0.84f, s * 0.05f, p)
            }
            6 -> {
                cloud(canvas, s * 0.04f, 0f, s * 0.92f, Color.argb(235, 190, 196, 208))
                val b = Path()
                b.moveTo(s * 0.55f, s * 0.62f)
                b.lineTo(s * 0.40f, s * 0.84f)
                b.lineTo(s * 0.52f, s * 0.84f)
                b.lineTo(s * 0.44f, s * 1.0f)
                b.lineTo(s * 0.68f, s * 0.76f)
                b.lineTo(s * 0.55f, s * 0.76f)
                b.close()
                p.style = Paint.Style.FILL
                p.color = Color.rgb(255, 204, 0)
                canvas.drawPath(b, p)
            }
            else -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.08f
                p.strokeCap = Paint.Cap.ROUND
                p.color = Color.argb(220, 230, 235, 242)
                for (i in 0 until 3) {
                    val y = s * (0.32f + i * 0.2f)
                    canvas.drawLine(s * 0.15f, y, s * 0.85f, y, p)
                }
            }
        }
    }
}

// glass look: blurred wallpaper behind the view + tint + thin border (the blur lines up with the real wallpaper)
class GlassDrawable(
    private val host: View,
    private val root: View,
    private val sw: Int,
    private val sh: Int,
    private val radius: Float
) : Drawable() {
    var blur: Bitmap? = null
    var glassTint: Int = Color.argb(110, 18, 20, 28)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val m = Matrix()
    private val rect = RectF()

    override fun draw(c: Canvas) {
        rect.set(bounds)
        path.reset()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        c.save()
        c.clipPath(path)
        val bmp = blur
        if (bmp != null) {
            val a = IntArray(2)
            val r = IntArray(2)
            host.getLocationInWindow(a)
            root.getLocationInWindow(r)
            val s = maxOf(sw.toFloat() / bmp.width, sh.toFloat() / bmp.height)
            val dx = (sw - bmp.width * s) / 2f - (a[0] - r[0])
            val dy = (sh - bmp.height * s) / 2f - (a[1] - r[1])
            m.reset()
            m.postScale(s, s)
            m.postTranslate(dx, dy)
            c.drawBitmap(bmp, m, paint)
        }
        c.drawColor(glassTint)
        c.restore()
        val focused = host.isFocused
        line.style = Paint.Style.STROKE
        line.strokeWidth = host.resources.displayMetrics.density * (if (focused) 2.5f else 1f)
        line.color = if (focused) Color.WHITE else Color.argb(100, 255, 255, 255)
        rect.inset(line.strokeWidth / 2f, line.strokeWidth / 2f)
        c.drawRoundRect(rect, radius, radius, line)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(cf: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class TopBarHandle(
    private val act: Activity,
    private val prefs: SharedPreferences,
    val container: FrameLayout,
    private val weatherPill: LinearLayout,
    private val datePill: LinearLayout,
    private val avatar: TextView,
    private val wIcon: WeatherIconView,
    private val wTemp: TextView,
    private val wCond: TextView,
    private val wCity: TextView,
    private val glass: List<GlassDrawable>
) {
    var blurBmp: Bitmap? = null

    fun owns(v: View?): Boolean = v != null && (v === weatherPill || v === datePill)

    fun setFocusable(f: Boolean) {
        weatherPill.isFocusable = f
        datePill.isFocusable = f
    }

    fun setBlur(b: Bitmap?) {
        blurBmp = b
        for (g in glass) {
            g.blur = b
            g.invalidateSelf()
        }
    }

    fun setGlass(mode: Int) {
        val c = when (mode) {
            0 -> Color.argb(110, 18, 20, 28)
            1 -> Color.argb(85, 255, 255, 255)
            else -> Color.argb(30, 255, 255, 255)
        }
        for (g in glass) {
            g.glassTint = c
            g.invalidateSelf()
        }
    }

    fun refreshProfile() {
        avatar.text = Profile.avatar(prefs)
    }

    fun refreshWeather(force: Boolean) {
        Weather.update(prefs, force) { d ->
            if (d == null) {
                weatherPill.visibility = View.GONE
            } else {
                wIcon.kind = Weather.kind(d.code, d.day)
                wIcon.invalidate()
                wTemp.text = d.temp.toString() + "\u00B0"
                wCond.text = Weather.describe(d.code)
                wCity.text = d.city
                wCity.visibility = if (d.city.isEmpty()) View.GONE else View.VISIBLE
                weatherPill.visibility = View.VISIBLE
            }
        }
    }
}

object TopBar {
    fun install(
        act: Activity, root: FrameLayout, prefs: SharedPreferences, sw: Int, sh: Int,
        onOpenSettings: () -> Unit
    ): TopBarHandle {
        // every size below is in "reference pixels" of a 1080p screen, scaled to the real screen height
        val u = sh / 1080f
        fun p(v: Float): Int = (v * u).toInt()
        fun size(t: TextView, v: Float) {
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, v * u)
        }

        val container = FrameLayout(act)
        container.clipChildren = false
        val glass = ArrayList<GlassDrawable>()

        // weather pill (top left)
        val wp = LinearLayout(act)
        wp.orientation = LinearLayout.HORIZONTAL
        wp.gravity = Gravity.CENTER_VERTICAL
        wp.setPadding(p(18f), p(11f), p(26f), p(11f))
        wp.isFocusable = true
        wp.isClickable = true
        wp.isLongClickable = true
        wp.visibility = View.GONE
        val wg = GlassDrawable(wp, root, sw, sh, p(31f).toFloat())
        wp.background = wg
        glass.add(wg)
        val wIcon = WeatherIconView(act)
        wp.addView(wIcon, LinearLayout.LayoutParams(p(30f), p(30f)))
        val wTemp = TextView(act)
        size(wTemp, 30f)
        wTemp.setTextColor(Color.WHITE)
        val tl = LinearLayout.LayoutParams(-2, -2)
        tl.marginStart = p(10f)
        wp.addView(wTemp, tl)
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        val wCond = TextView(act)
        size(wCond, 16f)
        wCond.setTextColor(Color.WHITE)
        wCond.setSingleLine()
        val wCity = TextView(act)
        size(wCity, 13f)
        wCity.setTextColor(Color.argb(170, 255, 255, 255))
        wCity.setSingleLine()
        col.addView(wCond)
        col.addView(wCity)
        val cl = LinearLayout.LayoutParams(-2, -2)
        cl.marginStart = p(10f)
        wp.addView(col, cl)
        wp.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.06f else 1f).scaleY(if (has) 1.06f else 1f).setDuration(120).start()
            v.invalidate()
        }
        val wlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        wlp.setMargins(p(90f), p(50f), 0, 0)
        container.addView(wp, wlp)

        // date + time pill with the profile avatar (top right)
        val dpill = LinearLayout(act)
        dpill.orientation = LinearLayout.HORIZONTAL
        dpill.gravity = Gravity.CENTER_VERTICAL
        dpill.setPadding(p(26f), p(11f), p(11f), p(11f))
        dpill.isFocusable = true
        dpill.isClickable = true
        val dg = GlassDrawable(dpill, root, sw, sh, p(31f).toFloat())
        dpill.background = dg
        glass.add(dg)
        val clock = TextClock(act)
        clock.format12Hour = "EEE, MMM d  h:mm a"
        clock.format24Hour = "EEE, MMM d  HH:mm"
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24f * u)
        clock.setTextColor(Color.WHITE)
        dpill.addView(clock)
        val avatar = TextView(act)
        size(avatar, 22f)
        avatar.gravity = Gravity.CENTER
        val ab = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(90, 220, 255), Color.rgb(10, 132, 255))
        )
        ab.shape = GradientDrawable.OVAL
        avatar.background = ab
        val al = LinearLayout.LayoutParams(p(40f), p(40f))
        al.marginStart = p(14f)
        dpill.addView(avatar, al)
        dpill.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.06f else 1f).scaleY(if (has) 1.06f else 1f).setDuration(120).start()
            v.invalidate()
        }
        dpill.setOnClickListener { onOpenSettings() }
        val dlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        dlp.setMargins(0, p(50f), p(53f), 0)
        container.addView(dpill, dlp)

        root.addView(container, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val handle = TopBarHandle(act, prefs, container, wp, dpill, avatar, wIcon, wTemp, wCond, wCity, glass)
        wp.setOnClickListener { WeatherPanel.show(act, prefs, handle.blurBmp) }
        wp.setOnLongClickListener {
            handle.refreshWeather(true)
            true
        }
        handle.refreshProfile()
        return handle
    }
}
