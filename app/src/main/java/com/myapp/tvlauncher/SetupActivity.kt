package com.myapp.tvlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class SetupActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var content: LinearLayout
    private lateinit var dots: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val rows = ArrayList<View>()
    private val avatarViews = ArrayList<TextView>()
    private var page = 0
    private var focusIdx = 0
    private var greetIdx = 0
    private var greetView: TextView? = null

    private val greetings = listOf("Welcome", "\u0928\u092E\u0938\u094D\u0924\u0947", "Bienvenido", "Bienvenue", "Willkommen", "Benvenuto", "Bem-vindo")
    private val avatars = listOf("\uD83E\uDD8A", "\uD83D\uDC3C", "\uD83D\uDC2F", "\uD83E\uDD81", "\uD83D\uDC38", "\uD83D\uDC28", "\uD83D\uDC19", "\uD83E\uDD84", "\uD83D\uDC36", "\uD83D\uDC31")

    private val greetRunnable = object : Runnable {
        override fun run() {
            greetIdx = (greetIdx + 1) % greetings.size
            greetView?.text = greetings[greetIdx]
            handler.postDelayed(this, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.isVerticalScrollBarEnabled = false
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.gravity = Gravity.CENTER
        sv.addView(content, FrameLayout.LayoutParams(-1, -2))
        val w = (resources.displayMetrics.widthPixels * 0.46f).toInt()
        val lp = FrameLayout.LayoutParams(w, -1, Gravity.CENTER_HORIZONTAL)
        lp.bottomMargin = px(50)
        root.addView(sv, lp)

        dots = LinearLayout(this)
        dots.orientation = LinearLayout.HORIZONTAL
        dots.gravity = Gravity.CENTER
        val dl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        dl.bottomMargin = px(24)
        root.addView(dots, dl)

        setContentView(root)
        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(greetRunnable)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (page > 0) {
            page--
            focusIdx = 0
            render()
        } else {
            finish()
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun next() {
        page++
        focusIdx = 0
        render()
    }

    private fun header(title: String, sub: String) {
        val t = TextView(this)
        t.text = title
        t.textSize = 38f
        t.setTextColor(Color.WHITE)
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        content.addView(t, LinearLayout.LayoutParams(-1, -2))
        val s = TextView(this)
        s.text = sub
        s.textSize = 14f
        s.setTextColor(Color.argb(150, 255, 255, 255))
        s.gravity = Gravity.CENTER
        val sl = LinearLayout.LayoutParams(-1, -2)
        sl.topMargin = px(6)
        sl.bottomMargin = px(22)
        content.addView(s, sl)
    }

    private fun addRow(title: String, sub: String?, checked: Boolean, onClick: () -> Unit) {
        val idx = rows.size
        val v = optionRow(this, title, sub, null, checked) {
            focusIdx = idx
            onClick()
        }
        rows.add(v)
        content.addView(v)
    }

    private fun updateDots() {
        dots.removeAllViews()
        if (page < 1 || page > 6) return
        for (i in 1..6) {
            val d = View(this)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(if (i == page) Color.WHITE else Color.argb(80, 255, 255, 255))
            d.background = g
            val lp = LinearLayout.LayoutParams(px(7), px(7))
            lp.setMargins(px(5), 0, px(5), 0)
            dots.addView(d, lp)
        }
    }

    private fun render() {
        handler.removeCallbacks(greetRunnable)
        content.removeAllViews()
        rows.clear()
        avatarViews.clear()
        greetView = null
        when (page) {
            0 -> welcomePage()
            1 -> profilePage()
            2 -> lookPage()
            3 -> iconPage()
            4 -> shelfPage()
            5 -> weatherPage()
            6 -> homePage()
            else -> donePage()
        }
        updateDots()
        content.post {
            if (rows.isNotEmpty()) rows[focusIdx.coerceIn(0, rows.size - 1)].requestFocus()
        }
    }

    private fun askText(title: String, current: String, onOk: (String) -> Unit) {
        val et = EditText(this)
        et.setText(current)
        et.setSelectAllOnFocus(true)
        et.setSingleLine()
        AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ ->
                val v = et.text.toString().trim()
                if (v.isNotEmpty()) onOk(v)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- pages

    private fun welcomePage() {
        val g = TextView(this)
        g.text = greetings[0]
        g.textSize = 56f
        g.setTextColor(Color.WHITE)
        g.typeface = Typeface.DEFAULT_BOLD
        g.gravity = Gravity.CENTER
        content.addView(g, LinearLayout.LayoutParams(-1, -2))
        greetView = g
        val s = TextView(this)
        s.text = "Welcome to Pixel TV for your TV."
        s.textSize = 14f
        s.setTextColor(Color.argb(150, 255, 255, 255))
        s.gravity = Gravity.CENTER
        val sl = LinearLayout.LayoutParams(-1, -2)
        sl.topMargin = px(8)
        sl.bottomMargin = px(26)
        content.addView(s, sl)
        addRow("Get Started", "Start setup wizard", false) { next() }
        val f = TextView(this)
        f.text = "Apple TV style launcher"
        f.textSize = 12f
        f.setTextColor(Color.argb(110, 255, 255, 255))
        f.gravity = Gravity.CENTER
        val fl = LinearLayout.LayoutParams(-1, -2)
        fl.topMargin = px(60)
        content.addView(f, fl)
        handler.postDelayed(greetRunnable, 3000)
    }

    private fun avatarBg(selected: Boolean, focused: Boolean): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(Color.rgb(43, 43, 46))
        if (focused) g.setStroke(px(3), Color.WHITE)
        else if (selected) g.setStroke(px(3), Color.rgb(52, 199, 89))
        return g
    }

    private fun profilePage() {
        header("Create Your Profile", "Choose your name and avatar shown in the status bar.")
        val name = prefs.getString("profile_name", "My TV") ?: "My TV"
        addRow("Name", name, false) {
            askText("Your Name", name) {
                prefs.edit().putString("profile_name", it).apply()
                render()
            }
        }
        val sel = prefs.getInt("profile_avatar", 0)
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        val strip = LinearLayout(this)
        strip.orientation = LinearLayout.HORIZONTAL
        strip.gravity = Gravity.CENTER
        for (i in avatars.indices) {
            val a = TextView(this)
            a.text = avatars[i]
            a.textSize = 24f
            a.gravity = Gravity.CENTER
            a.isFocusable = true
            a.isClickable = true
            a.background = avatarBg(i == sel, false)
            a.setOnFocusChangeListener { _, has ->
                a.background = avatarBg(i == prefs.getInt("profile_avatar", 0), has)
            }
            a.setOnClickListener {
                prefs.edit().putInt("profile_avatar", i).apply()
                for (j in avatarViews.indices) avatarViews[j].background = avatarBg(j == i, avatarViews[j].hasFocus())
            }
            avatarViews.add(a)
            val lp = LinearLayout.LayoutParams(px(46), px(46))
            lp.setMargins(px(5), px(8), px(5), px(8))
            strip.addView(a, lp)
        }
        hs.addView(strip)
        content.addView(hs, LinearLayout.LayoutParams(-1, -2))
        addRow("Continue", null, false) { next() }
    }

    private fun applyGlassPref() {
        val dark = prefs.getBoolean("dark", true)
        val kind = prefs.getInt("glass_kind", 0)
        val g = if (dark) 0 else if (kind == 0) 2 else 1
        prefs.edit().putInt("glass", g).apply()
    }

    private fun lookPage() {
        header("Look & Style", "Choose the glass aesthetic and dark mode for menus and panels.")
        val kind = prefs.getInt("glass_kind", 0)
        val dark = prefs.getBoolean("dark", true)
        addRow("Liquid Glass", "Translucent, refractive fluid glass effect", kind == 0) {
            prefs.edit().putInt("glass_kind", 0).apply()
            applyGlassPref()
            render()
        }
        addRow("Frosted Glass", "Classic soft blurred surface", kind == 1) {
            prefs.edit().putInt("glass_kind", 1).apply()
            applyGlassPref()
            render()
        }
        addRow("Dark Mode", "Deep black surfaces and dark styling", dark) {
            prefs.edit().putBoolean("dark", !dark).apply()
            applyGlassPref()
            render()
        }
        addRow("Continue", null, false) { next() }
    }

    private fun iconPage() {
        header("Icon Style", "Choose the visual style for your app tiles.")
        val prev = LinearLayout(this)
        prev.orientation = LinearLayout.HORIZONTAL
        prev.gravity = Gravity.CENTER
        val pb = GradientDrawable()
        pb.cornerRadius = px(14).toFloat()
        pb.setColor(Color.rgb(32, 32, 35))
        prev.background = pb
        prev.setPadding(px(8), px(8), px(8), px(8))
        for (c in listOf(Color.rgb(230, 50, 40), Color.rgb(30, 100, 220), Color.rgb(40, 160, 80))) {
            val tile = View(this)
            val g = GradientDrawable()
            g.cornerRadius = px(8).toFloat()
            g.setColor(c)
            tile.background = g
            val lp = LinearLayout.LayoutParams(px(64), px(40))
            lp.setMargins(px(5), px(5), px(5), px(5))
            prev.addView(tile, lp)
        }
        val pl = LinearLayout.LayoutParams(-2, -2)
        pl.bottomMargin = px(16)
        content.addView(prev, pl)
        val style = prefs.getString("icon_style", "banners") ?: "banners"
        addRow("tvOS Icons", "Centered logos on glass tiles", style == "tvos") {
            prefs.edit().putString("icon_style", "tvos").apply()
            render()
        }
        addRow("Original Banners (Default)", "Use each app's standard Android TV banner artwork", style == "banners") {
            prefs.edit().putString("icon_style", "banners").apply()
            render()
        }
        addRow("Continue", null, false) { next() }
    }

    private fun shelfPage() {
        header("Top Shelf", "Choose what content appears at the top of your Home screen behind the dock.")
        val cur = prefs.getString("shelf", "continue_app") ?: "continue_app"
        val opts = listOf(
            Triple("continue_app", "App-specific Continue Watching", "Shows what you were watching in the focused app"),
            Triple("news", "Top Shelf (Recommendations & News)", "Curated streaming picks and live news feeds"),
            Triple("continue_all", "All Continue Watching", "Combines recent playback from all streaming apps"),
            Triple("off", "Off", "Clean stage artwork and app banners")
        )
        for (o in opts) {
            addRow(o.second, o.third, cur == o.first) {
                prefs.edit().putString("shelf", o.first).apply()
                render()
            }
        }
        addRow("Continue", null, false) { next() }
    }

    private fun weatherPage() {
        header("Weather", "A live weather pill on the home screen with conditions and temperature.")
        val mode = prefs.getString("weather_mode", "auto") ?: "auto"
        val city = prefs.getString("weather_city", "") ?: ""
        addRow("Use My Location", "Auto-detect location from internet connection", mode == "auto") {
            prefs.edit().putString("weather_mode", "auto").apply()
            render()
        }
        addRow("Choose Another City\u2026", if (city.isEmpty()) "Search and select any city" else city, mode == "city") {
            askText("City name", city) {
                prefs.edit().putString("weather_city", it).putString("weather_mode", "city").apply()
                render()
            }
        }
        addRow("Don't Show Weather", "Hide weather pill from the home screen", mode == "off") {
            prefs.edit().putString("weather_mode", "off").apply()
            render()
        }
        addRow("Continue", null, false) { next() }
    }

    private fun homePage() {
        header("Default Launcher & Usage Access", "Set Pixel TV as your primary TV Home screen. Usage access powers Recent Apps.")
        addRow("Make Pixel TV the Home Screen", "Set Pixel TV as default launcher", false) {
            try {
                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "Press the Home button and choose Pixel TV, then Always", Toast.LENGTH_LONG).show()
            }
        }
        addRow("Allow Usage Access", "Needed for the Recent Apps screen", false) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "Not available on this TV. You can allow it later with ADB", Toast.LENGTH_LONG).show()
            }
        }
        addRow("Continue", null, false) { next() }
    }

    private fun donePage() {
        val circle = FrameLayout(this)
        val cb = GradientDrawable()
        cb.shape = GradientDrawable.OVAL
        cb.setColor(Color.rgb(52, 199, 89))
        circle.background = cb
        val ck = CheckView(this)
        ck.tint = Color.WHITE
        circle.addView(ck, FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER))
        val cl = LinearLayout.LayoutParams(px(80), px(80))
        cl.bottomMargin = px(16)
        content.addView(circle, cl)
        header("You're All Set", "Setup is complete. You can change any of these settings anytime or run setup again from Settings.")
        addRow("Go to Home Screen", null, false) {
            prefs.edit().putBoolean("setup_done", true).putBoolean("style_dirty", true).apply()
            finish()
        }
    }
}
