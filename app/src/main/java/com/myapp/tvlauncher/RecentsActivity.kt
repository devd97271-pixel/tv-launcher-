package com.myapp.tvlauncher

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class RecentsActivity : Activity() {

    private lateinit var row: LinearLayout
    private lateinit var hsv: HorizontalScrollView
    private lateinit var ramText: TextView
    private lateinit var ramFill: View
    private val handler = Handler(Looper.getMainLooper())

    private fun cardW(): Int {
        val v = getSharedPreferences("launcher", Context.MODE_PRIVATE).getInt("recents_card", 1)
        return when (v) {
            0 -> px(230)
            2 -> px(350)
            else -> px(290)
        }
    }

    private fun cardH(): Int = cardW() * 10 / 16

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.argb(235, 10, 11, 16)))
        val prefs = getSharedPreferences("launcher", Context.MODE_PRIVATE)

        val root = FrameLayout(this).apply {
            clipChildren = false
        }

        // Top-left title: Recent Apps
        val title = TextView(this).apply {
            text = "Recent Apps"
            textSize = 28f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            setMargins(px(54), px(34), 0, 0)
        })

        // Top-right RAM usage pill
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18), px(10), px(18), px(10))
            background = GradientDrawable().apply {
                cornerRadius = px(18).toFloat()
                setColor(Color.argb(65, 255, 255, 255))
                setStroke(px(1), Color.argb(55, 255, 255, 255))
            }
            visibility = if (prefs.getBoolean("recents_ram", true)) View.VISIBLE else View.GONE
        }

        ramText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.argb(230, 255, 255, 255))
        }
        pill.addView(ramText)

        val bar = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = px(3).toFloat()
                setColor(Color.argb(70, 255, 255, 255))
            }
        }
        ramFill = View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = px(3).toFloat()
                setColor(Color.WHITE)
            }
        }
        bar.addView(ramFill, FrameLayout.LayoutParams(0, -1))
        pill.addView(bar, LinearLayout.LayoutParams(px(230), px(5)).apply {
            topMargin = px(6)
        })

        root.addView(pill, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, px(32), px(54), 0)
        })

        // Horizontal carousel of recent cards
        hsv = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
        }
        row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            minimumWidth = resources.displayMetrics.widthPixels
            setPadding(px(48), px(36), px(48), px(36))
        }
        hsv.addView(row, FrameLayout.LayoutParams(-2, -2))
        root.addView(hsv, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))

        val hint = TextView(this).apply {
            text = "Press Up (or long-press) on an app to close it"
            textSize = 13f
            setTextColor(Color.argb(150, 255, 255, 255))
        }
        root.addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = px(24)
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        updateRam()
        buildCards()
    }

    private fun updateRam() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val total = mi.totalMem.toDouble()
        val used = (total - mi.availMem.toDouble()).coerceAtLeast(0.0)
        val gb = 1024.0 * 1024.0 * 1024.0
        val ratio = if (total > 0.0) (used / total).coerceIn(0.0, 1.0) else 0.0
        ramText.text = "RAM %.1f GB used of %.1f GB".format(used / gb, total / gb)
        val lp = ramFill.layoutParams
        lp.width = (px(230) * ratio).toInt()
        ramFill.layoutParams = lp
    }

    private fun buildCards() {
        row.removeAllViews()
        val pkgs = RecentLog.apps(this)
        if (pkgs.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No recent apps yet. Apps you open will show up here."
                textSize = 18f
                setTextColor(Color.argb(190, 255, 255, 255))
            }
            row.addView(empty)
            return
        }

        pkgs.forEachIndexed { index, pkg ->
            val cardCell = makeCard(pkg)
            cardCell.alpha = 0f
            cardCell.translationX = px(40).toFloat()
            row.addView(cardCell)
            cardCell.animate()
                .alpha(1f)
                .translationX(0f)
                .setStartDelay((index * 45L).coerceAtMost(240L))
                .setDuration(240L)
                .setInterpolator(OvershootInterpolator(0.9f))
                .start()
        }

        row.addView(makeCloseAll())
        row.post {
            row.getChildAt(0)?.let { firstCell ->
                val target = (firstCell as? LinearLayout)?.getChildAt(1) ?: firstCell
                target.requestFocus()
            }
        }
    }

    private fun focusRing(): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = px(18).toFloat()
            setStroke(px(3), Color.WHITE)
        }
    }

    private fun makeCard(pkg: String): View {
        val pm = packageManager
        val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
        val icon: Drawable? = try {
            pm.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
        val banner: Drawable? = try {
            pm.getApplicationBanner(pkg)
        } catch (_: Exception) {
            null
        }

        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
        }

        // App icon + app title above card (matches video)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val small = ImageView(this).apply {
            setImageDrawable(icon)
        }
        head.addView(small, LinearLayout.LayoutParams(px(20), px(20)))

        val nameTv = TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.argb(225, 255, 255, 255))
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        head.addView(nameTv, LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = px(8)
        })
        cell.addView(head, LinearLayout.LayoutParams(-2, -2).apply {
            bottomMargin = px(8)
            marginStart = px(4)
        })

        // Main card surface
        val card = FrameLayout(this).apply {
            tag = pkg
            isFocusable = true
            isClickable = true
            isLongClickable = true
            clipToOutline = true
            outlineProvider = roundOutlineProvider(px(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(42, 44, 54), Color.rgb(18, 20, 26))
            ).apply {
                cornerRadius = px(18).toFloat()
            }
        }

        val iv = ImageView(this)
        TileArt.apply(this, card, iv, pkg, banner, icon, null, cardH(), "tvos", px(18))
        card.addView(iv, FrameLayout.LayoutParams(-1, -1))

        card.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) 1.09f else 1f)
                .scaleY(if (hasFocus) 1.09f else 1f)
                .translationY(if (hasFocus) -px(6).toFloat() else 0f)
                .setDuration(150L)
                .setInterpolator(OvershootInterpolator(1.05f))
                .start()
            card.foreground = if (hasFocus) focusRing() else null
            nameTv.setTextColor(if (hasFocus) Color.WHITE else Color.argb(190, 255, 255, 255))
            if (hasFocus) {
                val targetX = (cell.left - px(48)).coerceAtLeast(0)
                hsv.smoothScrollTo(targetX, 0)
            }
        }

        card.setOnClickListener {
            RecentLog.log(this, pkg)
            Ui.launchApp(this, pkg)
            finish()
        }

        card.setOnLongClickListener {
            closeCard(card)
            true
        }

        cell.addView(card, LinearLayout.LayoutParams(cardW(), cardH()))
        cell.layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
            setMargins(px(14), 0, px(14), 0)
        }
        return cell
    }

    private fun makeCloseAll(): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val btn = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(65, 255, 255, 255))
                setStroke(px(1), Color.argb(75, 255, 255, 255))
            }
        }
        val trash = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_delete)
            setColorFilter(Color.WHITE)
        }
        btn.addView(trash, FrameLayout.LayoutParams(px(26), px(26), Gravity.CENTER))

        val label = TextView(this).apply {
            text = "Close All"
            textSize = 13f
            setTextColor(Color.WHITE)
        }

        btn.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) 1.14f else 1f)
                .scaleY(if (hasFocus) 1.14f else 1f)
                .setDuration(140L)
                .start()
            btn.foreground = if (hasFocus) GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(px(3), Color.WHITE)
            } else null
        }
        btn.setOnClickListener { closeAll() }

        cell.addView(btn, LinearLayout.LayoutParams(px(62), px(62)))
        cell.addView(label, LinearLayout.LayoutParams(-2, -2).apply {
            topMargin = px(8)
        })
        cell.layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
            setMargins(px(28), px(22), px(16), 0)
        }
        return cell
    }

    private fun killApp(pkg: String) {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        try {
            am.killBackgroundProcesses(pkg)
        } catch (_: Exception) {
        }
        RecentLog.forget(this, pkg)
    }

    private fun closeCard(card: View) {
        val pkg = card.tag as? String ?: return
        val cell = card.parent as? View ?: return
        val idx = row.indexOfChild(cell)
        killApp(pkg)

        cell.animate()
            .translationY(-px(240).toFloat())
            .scaleX(0.85f)
            .scaleY(0.85f)
            .alpha(0f)
            .setDuration(240L)
            .withEndAction {
                row.removeView(cell)
                if (row.childCount > 1) {
                    val nextCell = row.getChildAt(minOf(idx, row.childCount - 1))
                    val focusTarget = (nextCell as? LinearLayout)?.getChildAt(1) ?: nextCell
                    focusTarget?.requestFocus()
                } else {
                    buildCards()
                }
                handler.postDelayed({ updateRam() }, 650L)
            }
            .start()
    }

    private fun closeAll() {
        for (i in 0 until row.childCount) {
            val cell = row.getChildAt(i)
            val card = (cell as? LinearLayout)?.getChildAt(1)
            val pkg = card?.tag as? String
            if (pkg != null) {
                killApp(pkg)
                cell.animate()
                    .translationY(-px(240).toFloat())
                    .scaleX(0.85f)
                    .scaleY(0.85f)
                    .alpha(0f)
                    .setDelay((i * 35L).coerceAtMost(210L))
                    .setDuration(240L)
                    .start()
            }
        }
        RecentLog.clear(this)
        handler.postDelayed({
            buildCards()
            updateRam()
        }, 460L)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN && e.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            val f = currentFocus
            if (f != null && f.tag is String) {
                closeCard(f)
                return true
            }
        }
        return super.dispatchKeyEvent(e)
    }
}
