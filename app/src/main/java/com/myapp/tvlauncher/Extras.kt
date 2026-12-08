package com.myapp.tvlauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// small pill at the top that shows the focused dock app
object Island {
    private val handler = Handler(Looper.getMainLooper())
    private var host: Activity? = null
    private var pill: LinearLayout? = null
    private var icon: ImageView? = null
    private var label: TextView? = null
    private var hideTask: Runnable? = null

    private fun ensure(act: Activity) {
        if (pill != null && host === act) return
        host = act
        val content = act.findViewById<ViewGroup>(android.R.id.content)
        val p = LinearLayout(act)
        p.orientation = LinearLayout.HORIZONTAL
        p.gravity = Gravity.CENTER_VERTICAL
        p.setPadding(act.px(14), act.px(7), act.px(18), act.px(7))
        val bg = GradientDrawable()
        bg.cornerRadius = act.px(26).toFloat()
        bg.setColor(Color.argb(200, 16, 18, 26))
        bg.setStroke(act.px(1), Color.argb(70, 255, 255, 255))
        p.background = bg
        val ic = ImageView(act)
        p.addView(ic, LinearLayout.LayoutParams(act.px(24), act.px(24)))
        val tv = TextView(act)
        tv.textSize = 15f
        tv.setTextColor(Color.WHITE)
        tv.setSingleLine()
        val tl = LinearLayout.LayoutParams(-2, -2)
        tl.marginStart = act.px(10)
        p.addView(tv, tl)
        p.alpha = 0f
        p.visibility = View.GONE
        content.addView(p, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        pill = p
        icon = ic
        label = tv
    }

    fun show(act: Activity, item: AppItem, name: String) {
        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("island_on", true)) return
        val showNames = prefs.getBoolean("island_names", true)
        if (!showNames && item.icon == null) return
        ensure(act)
        val p = pill ?: return
        val ic = icon ?: return
        val tv = label ?: return
        tv.text = name
        tv.visibility = if (showNames) View.VISIBLE else View.GONE
        if (item.icon != null) {
            ic.setImageDrawable(item.icon)
            ic.visibility = View.VISIBLE
        } else {
            ic.visibility = View.GONE
        }
        val lp = p.layoutParams as FrameLayout.LayoutParams
        val pos = prefs.getInt("island_pos", 0)
        lp.gravity = if (pos == 1) Gravity.TOP or Gravity.START
        else if (pos == 2) Gravity.TOP or Gravity.END
        else Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.setMargins(if (pos == 1) act.px(60) else 0, act.px(26), if (pos == 2) act.px(260) else 0, 0)
        p.layoutParams = lp
        p.animate().cancel()
        p.visibility = View.VISIBLE
        p.animate().alpha(1f).setDuration(150).start()
        hideTask?.let { handler.removeCallbacks(it) }
        val t = Runnable {
            p.animate().alpha(0f).setDuration(250).withEndAction { p.visibility = View.GONE }.start()
        }
        hideTask = t
        handler.postDelayed(t, 2500)
    }
}

// animation played over the launcher while an app starts
object AppAnim {
    private val handler = Handler(Looper.getMainLooper())

    fun play(act: Activity, src: View?, prefs: SharedPreferences, action: () -> Unit) {
        val style = prefs.getInt("open_anim", 0)
        val dur = when (prefs.getInt("open_speed", 0)) {
            0 -> 240L
            1 -> 380L
            else -> 600L
        }
        val content = act.findViewById<ViewGroup>(android.R.id.content)
        if (src == null || src.width <= 0 || src.height <= 0 || content == null || content.width <= 0) {
            action()
            return
        }
        val a = IntArray(2)
        val b = IntArray(2)
        src.getLocationInWindow(a)
        content.getLocationInWindow(b)
        val w = src.width
        val h = src.height
        val x = (a[0] - b[0]).toFloat()
        val y = (a[1] - b[1]).toFloat()
        val sw = content.width.toFloat()
        val sh = content.height.toFloat()

        val overlay: View
        if (style == 1 || style == 2 || style == 3) {
            val v = View(act)
            v.setBackgroundColor(Color.rgb(12, 12, 18))
            content.addView(v, FrameLayout.LayoutParams(-1, -1))
            overlay = v
        } else {
            val iv = ImageView(act)
            val bmp = try {
                val bb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                src.draw(Canvas(bb))
                bb
            } catch (e: Exception) {
                null
            }
            iv.setImageBitmap(bmp)
            iv.scaleType = ImageView.ScaleType.FIT_XY
            content.addView(iv, FrameLayout.LayoutParams(w, h))
            iv.translationX = x
            iv.translationY = y
            overlay = iv
        }

        when (style) {
            1 -> {
                overlay.visibility = View.INVISIBLE
                overlay.post {
                    overlay.visibility = View.VISIBLE
                    val r = Math.hypot(sw.toDouble(), sh.toDouble()).toFloat()
                    val an = ViewAnimationUtils.createCircularReveal(
                        overlay, (x + w / 2f).toInt(), (y + h / 2f).toInt(), 0f, r
                    )
                    an.duration = dur
                    an.start()
                }
            }
            2 -> {
                overlay.alpha = 0f
                overlay.animate().alpha(1f).setDuration(dur).start()
            }
            3 -> {
                overlay.translationY = sh
                overlay.animate().translationY(0f).setDuration(dur).start()
            }
            4 -> {
                overlay.animate().scaleX(1.3f).scaleY(1.3f).alpha(0f).setDuration(dur).start()
            }
            else -> {
                val s = maxOf(sw / w, sh / h) * 1.05f
                overlay.animate()
                    .translationX((sw - w) / 2f)
                    .translationY((sh - h) / 2f)
                    .scaleX(s)
                    .scaleY(s)
                    .alpha(0.15f)
                    .setDuration(dur)
                    .start()
            }
        }

        handler.postDelayed({ action() }, 90)
        handler.postDelayed({
            try {
                content.removeView(overlay)
            } catch (e: Exception) {
            }
        }, dur + 1800)
    }
}

// extra rows for Settings -> Home Screen
object ExtraPages {
    private val animNames = listOf("Zoom from icon", "Reveal from icon", "Fade", "Rise", "Pop")
    private val speedNames = listOf("Fast", "Normal", "Slow")
    private val outlineNames = listOf("Thin", "Medium", "Thick")
    private val outlineDp = listOf(2, 3, 5)
    private val posNames = listOf("Top Center", "Top Left", "Top Right")

    fun homeRows(
        prefs: SharedPreferences,
        menu: (String, List<MenuItem>) -> Unit,
        refreshPage: () -> Unit,
        refreshIcons: () -> Unit
    ): List<SRow> {

        fun pick(title: String, names: List<String>, onPick: (Int) -> Unit) {
            menu(title, names.mapIndexed { i, n ->
                MenuItem(n) {
                    onPick(i)
                    refreshPage()
                }
            })
        }

        return listOf(
            SRow("Icon Pack", Color.rgb(255, 159, 10),
                value = { if (prefs.getString("icon_style", "banners") == "tvos") "tvOS" else "Original" },
                onClick = {
                    pick("Icon Pack", listOf("Original (app banners)", "tvOS")) { i ->
                        prefs.edit().putString("icon_style", if (i == 1) "tvos" else "banners").apply()
                        refreshIcons()
                    }
                }),
            SRow("Focus Outline", Color.rgb(10, 132, 255),
                toggle = { prefs.getBoolean("focus_outline", true) },
                onClick = {
                    prefs.edit().putBoolean("focus_outline", !prefs.getBoolean("focus_outline", true)).apply()
                    refreshPage()
                }),
            SRow("Outline Thickness", Color.rgb(90, 200, 250),
                value = {
                    val i = outlineDp.indexOf(prefs.getInt("outline_dp", 3))
                    outlineNames[if (i < 0) 1 else i]
                },
                onClick = {
                    pick("Outline Thickness", outlineNames) { i ->
                        prefs.edit().putInt("outline_dp", outlineDp[i]).apply()
                    }
                }),
            SRow("Folders", Color.rgb(142, 142, 147),
                value = { if (prefs.getString("folder_mode", "full") == "full") "Full screen" else "Window" },
                onClick = {
                    pick("Folders open as", listOf("Full screen", "Window")) { i ->
                        prefs.edit().putString("folder_mode", if (i == 0) "full" else "window").apply()
                    }
                }),
            SRow("App Opening Animation", Color.rgb(255, 69, 58),
                value = { animNames[prefs.getInt("open_anim", 0).coerceIn(0, animNames.size - 1)] },
                onClick = {
                    pick("App Opening Animation", animNames) { i ->
                        prefs.edit().putInt("open_anim", i).apply()
                    }
                }),
            SRow("Opening Speed", Color.rgb(52, 199, 89),
                value = { speedNames[prefs.getInt("open_speed", 0).coerceIn(0, speedNames.size - 1)] },
                onClick = {
                    pick("Opening Speed", speedNames) { i ->
                        prefs.edit().putInt("open_speed", i).apply()
                    }
                }),
            SRow("Dynamic Island", Color.rgb(175, 82, 222),
                toggle = { prefs.getBoolean("island_on", true) },
                onClick = {
                    prefs.edit().putBoolean("island_on", !prefs.getBoolean("island_on", true)).apply()
                    refreshPage()
                }),
            SRow("Island Position", Color.rgb(48, 176, 199),
                value = { posNames[prefs.getInt("island_pos", 0).coerceIn(0, posNames.size - 1)] },
                onClick = {
                    pick("Island Position", posNames) { i ->
                        prefs.edit().putInt("island_pos", i).apply()
                    }
                }),
            SRow("Show Names", Color.rgb(255, 159, 10),
                toggle = { prefs.getBoolean("island_names", true) },
                onClick = {
                    prefs.edit().putBoolean("island_names", !prefs.getBoolean("island_names", true)).apply()
                    refreshPage()
                })
        )
    }
}
