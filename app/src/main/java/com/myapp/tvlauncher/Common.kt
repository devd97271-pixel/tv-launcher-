package com.myapp.tvlauncher

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

fun Context.px(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun roundOutlineProvider(r: Int): ViewOutlineProvider = object : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(0, 0, view.width, view.height, r.toFloat())
    }
}

class CheckView(ctx: Context) : View(ctx) {
    var tint: Int = Color.rgb(52, 199, 89)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = height * 0.12f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = tint
        val path = Path()
        path.moveTo(width * 0.12f, height * 0.55f)
        path.lineTo(width * 0.4f, height * 0.82f)
        path.lineTo(width * 0.88f, height * 0.2f)
        canvas.drawPath(path, p)
    }
}

object Ui {
    fun launchApp(ctx: Context, pkg: String) {
        val pm = ctx.packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (i == null) {
            Toast.makeText(ctx, "App not found", Toast.LENGTH_SHORT).show()
            return
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Could not open the app", Toast.LENGTH_SHORT).show()
        }
    }

    // list of (package, label) of all launchable apps except this launcher
    fun apps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val seen = LinkedHashMap<String, String>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val q = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(q, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == ctx.packageName || seen.containsKey(pkg)) continue
                seen[pkg] = ri.loadLabel(pm).toString()
            }
        }
        return seen.entries.map { Pair(it.key, it.value) }.sortedBy { it.second.lowercase() }
    }
}

// dark rounded row like the setup wizard: focused = white pill
fun optionRow(ctx: Context, title: String, sub: String?, value: String?, checked: Boolean, onClick: () -> Unit): View {
    val row = LinearLayout(ctx)
    row.orientation = LinearLayout.HORIZONTAL
    row.gravity = Gravity.CENTER_VERTICAL
    row.setPadding(ctx.px(18), ctx.px(12), ctx.px(18), ctx.px(12))
    row.isFocusable = true
    row.isClickable = true

    val col = LinearLayout(ctx)
    col.orientation = LinearLayout.VERTICAL
    val t = TextView(ctx)
    t.text = title
    t.textSize = 18f
    col.addView(t)
    var s: TextView? = null
    if (sub != null) {
        val st = TextView(ctx)
        st.text = sub
        st.textSize = 12f
        col.addView(st)
        s = st
    }
    row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))

    var v: TextView? = null
    if (value != null) {
        val vt = TextView(ctx)
        vt.text = value
        vt.textSize = 16f
        val vl = LinearLayout.LayoutParams(-2, -2)
        vl.marginStart = ctx.px(12)
        row.addView(vt, vl)
        v = vt
    }
    if (checked) {
        val ck = CheckView(ctx)
        val cl = LinearLayout.LayoutParams(ctx.px(22), ctx.px(22))
        cl.marginStart = ctx.px(12)
        row.addView(ck, cl)
    }

    fun paint(has: Boolean) {
        val bg = GradientDrawable()
        bg.cornerRadius = ctx.px(14).toFloat()
        bg.setColor(if (has) Color.argb(245, 245, 245, 247) else Color.rgb(43, 43, 46))
        row.background = bg
        t.setTextColor(if (has) Color.rgb(20, 20, 24) else Color.WHITE)
        s?.setTextColor(if (has) Color.argb(160, 20, 20, 24) else Color.argb(150, 255, 255, 255))
        v?.setTextColor(if (has) Color.argb(160, 20, 20, 24) else Color.argb(170, 255, 255, 255))
    }
    paint(false)
    row.setOnFocusChangeListener { _, has -> paint(has) }
    row.setOnClickListener { onClick() }
    val lp = LinearLayout.LayoutParams(-1, -2)
    lp.bottomMargin = ctx.px(8)
    row.layoutParams = lp
    return row
}

// glass popup menu (same look as the launcher menus)
fun glassMenu(act: Activity, title: String, items: List<MenuItem>) {
    val d = Dialog(act)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val card = LinearLayout(act)
    card.orientation = LinearLayout.VERTICAL
    val bg = GradientDrawable()
    bg.cornerRadius = act.px(26).toFloat()
    bg.setColor(Color.argb(242, 28, 30, 38))
    bg.setStroke(act.px(1), Color.argb(80, 255, 255, 255))
    card.background = bg
    card.setPadding(act.px(12), act.px(16), act.px(12), act.px(12))
    val t = TextView(act)
    t.text = title
    t.textSize = 20f
    t.setTextColor(Color.argb(200, 255, 255, 255))
    t.typeface = Typeface.DEFAULT_BOLD
    t.setPadding(act.px(16), 0, act.px(16), act.px(10))
    card.addView(t, LinearLayout.LayoutParams(-1, -2))
    val list = LinearLayout(act)
    list.orientation = LinearLayout.VERTICAL
    var first: View? = null
    for (mi in items) {
        val row = TextView(act)
        row.text = mi.text
        row.textSize = 20f
        val normal = if (mi.danger) Color.rgb(255, 105, 97) else Color.WHITE
        row.setTextColor(normal)
        row.setPadding(act.px(16), act.px(12), act.px(16), act.px(12))
        row.isFocusable = true
        row.isClickable = true
        row.setOnFocusChangeListener { vw, has ->
            val tv = vw as TextView
            if (has) {
                val pill = GradientDrawable()
                pill.cornerRadius = act.px(16).toFloat()
                pill.setColor(Color.argb(245, 255, 255, 255))
                tv.background = pill
                tv.setTextColor(if (mi.danger) Color.rgb(200, 40, 30) else Color.rgb(20, 20, 24))
            } else {
                tv.background = null
                tv.setTextColor(normal)
            }
        }
        row.setOnClickListener {
            d.dismiss()
            mi.action()
        }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = act.px(4)
        list.addView(row, lp)
        if (first == null) first = row
    }
    val sv = ScrollView(act)
    sv.addView(list)
    card.addView(sv, LinearLayout.LayoutParams(-1, -2))
    d.setContentView(card)
    val w = d.window
    if (w != null) {
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setLayout(act.px(440), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    d.show()
    first?.requestFocus()
}

// remote button -> action mapping (works while the launcher home screen is open)
object Remap {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    fun get(ctx: Context, code: Int): String? = sp(ctx).getString("kmap_$code", null)

    fun set(ctx: Context, code: Int, action: String?) {
        val e = sp(ctx).edit()
        if (action == null) e.remove("kmap_$code") else e.putString("kmap_$code", action)
        e.apply()
    }

    fun all(ctx: Context): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        for ((k, v) in sp(ctx).all) {
            if (k.startsWith("kmap_") && v is String) {
                val code = k.removePrefix("kmap_").toIntOrNull() ?: continue
                out.add(Pair(code, v))
            }
        }
        return out.sortedBy { it.first }
    }

    fun keyLabel(code: Int): String = when (code) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "Button " + (code - KeyEvent.KEYCODE_0)
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> "Button " + (code - KeyEvent.KEYCODE_NUMPAD_0)
        KeyEvent.KEYCODE_PROG_RED -> "Red button"
        KeyEvent.KEYCODE_PROG_GREEN -> "Green button"
        KeyEvent.KEYCODE_PROG_YELLOW -> "Yellow button"
        KeyEvent.KEYCODE_PROG_BLUE -> "Blue button"
        else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").replace('_', ' ').lowercase()
            .replaceFirstChar { it.uppercase() }
    }

    fun label(ctx: Context, action: String): String = when {
        action == "nothing" -> "Nothing"
        action == "mute" -> "Mute"
        action == "playpause" -> "Play / Pause"
        action == "settings" -> "Settings"
        action == "recents" -> "Recent Apps"
        action.startsWith("app:") -> {
            val pkg = action.removePrefix("app:")
            try {
                val pm = ctx.packageManager
                "Open " + pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))
            } catch (e: Exception) {
                "Open $pkg"
            }
        }
        else -> action
    }

    fun run(act: Activity, action: String) {
        when {
            action == "mute" -> {
                val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            }
            action == "playpause" -> {
                val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            }
            action == "settings" -> {
                try {
                    act.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    Toast.makeText(act, "Settings not available", Toast.LENGTH_SHORT).show()
                }
            }
            action == "recents" -> act.startActivity(Intent(act, RecentsActivity::class.java))
            action.startsWith("app:") -> Ui.launchApp(act, action.removePrefix("app:"))
        }
    }

    // returns true if this key has a mapping (the key press is then consumed)
    fun handle(act: Activity, code: Int): Boolean {
        val a = get(act, code) ?: return false
        run(act, a)
        return true
    }
}
