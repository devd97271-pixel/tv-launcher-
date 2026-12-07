package com.myapp.tvlauncher

import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class RecentsActivity : Activity() {

    private lateinit var row: LinearLayout
    private lateinit var ramText: TextView
    private lateinit var ramFill: View
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.argb(232, 8, 8, 14)))
        val root = FrameLayout(this)
        root.clipChildren = false

        val title = TextView(this)
        title.text = "Recent Apps"
        title.textSize = 30f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD
        val tl = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        tl.setMargins(px(60), px(36), 0, 0)
        root.addView(title, tl)

        // RAM pill (top right)
        val pill = LinearLayout(this)
        pill.orientation = LinearLayout.VERTICAL
        pill.gravity = Gravity.CENTER_HORIZONTAL
        pill.setPadding(px(22), px(10), px(22), px(12))
        val pb = GradientDrawable()
        pb.cornerRadius = px(22).toFloat()
        pb.setColor(Color.argb(70, 255, 255, 255))
        pill.background = pb
        ramText = TextView(this)
        ramText.textSize = 13f
        ramText.setTextColor(Color.WHITE)
        pill.addView(ramText)
        val bar = FrameLayout(this)
        val barBg = GradientDrawable()
        barBg.cornerRadius = px(3).toFloat()
        barBg.setColor(Color.argb(90, 255, 255, 255))
        bar.background = barBg
        ramFill = View(this)
        val fb = GradientDrawable()
        fb.cornerRadius = px(3).toFloat()
        fb.setColor(Color.WHITE)
        ramFill.background = fb
        bar.addView(ramFill, FrameLayout.LayoutParams(0, -1))
        val bl = LinearLayout.LayoutParams(px(220), px(6))
        bl.topMargin = px(6)
        pill.addView(bar, bl)
        val pl = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        pl.setMargins(0, px(34), px(60), 0)
        root.addView(pill, pl)

        val hsv = HorizontalScrollView(this)
        hsv.isHorizontalScrollBarEnabled = false
        hsv.clipChildren = false
        row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.clipChildren = false
        row.minimumWidth = resources.displayMetrics.widthPixels
        row.setPadding(px(44), px(30), px(44), px(30))
        hsv.addView(row, FrameLayout.LayoutParams(-2, -2))
        root.addView(hsv, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))

        val hint = TextView(this)
        hint.text = "Press Up on an app to close it"
        hint.textSize = 15f
        hint.setTextColor(Color.argb(160, 255, 255, 255))
        val hl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        hl.bottomMargin = px(30)
        root.addView(hint, hl)

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        updateRam()
        buildCards()
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun recentPackages(): List<String> {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24L * 60 * 60 * 1000, now)
            ?: return emptyList()
        val launchable = Ui.apps(this).map { it.first }.toSet()
        val sp = getSharedPreferences("launcher", Context.MODE_PRIVATE)
        return stats
            .filter { it.lastTimeUsed > 0 && it.packageName in launchable && it.lastTimeUsed > sp.getLong("closed_${it.packageName}", 0L) }
            .sortedByDescending { it.lastTimeUsed }
            .map { it.packageName }
            .distinct()
            .take(10)
    }

    private fun updateRam() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val total = mi.totalMem.toDouble()
        val used = total - mi.availMem.toDouble()
        val gb = 1024.0 * 1024.0 * 1024.0
        ramText.text = "Total " + "%.1f".format(used / gb) + " GB used of " + "%.1f".format(total / gb) + " GB"
        val lp = ramFill.layoutParams
        lp.width = (px(220) * (used / total)).toInt()
        ramFill.layoutParams = lp
    }

    private fun buildCards() {
        row.removeAllViews()
        if (!hasUsageAccess()) {
            showNoAccess()
            return
        }
        val pkgs = recentPackages()
        if (pkgs.isEmpty()) {
            val t = TextView(this)
            t.text = "No recent apps"
            t.textSize = 22f
            t.setTextColor(Color.argb(200, 255, 255, 255))
            row.addView(t)
            return
        }
        for (pkg in pkgs) row.addView(makeCard(pkg))
        row.addView(makeCloseAll())
        row.post { row.getChildAt(0)?.requestFocus() }
    }

    private fun showNoAccess() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val t = TextView(this)
        t.text = "Allow Usage access so Recent Apps can see which apps you used."
        t.textSize = 18f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        val tl = LinearLayout.LayoutParams(-1, -2)
        tl.bottomMargin = px(16)
        box.addView(t, tl)
        box.addView(optionRow(this, "Open Usage access settings", "Choose Pixel TV and turn it on", null, false) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "Not available on this TV. Use ADB: appops set com.myapp.tvlauncher GET_USAGE_STATS allow", Toast.LENGTH_LONG).show()
            }
        })
        row.addView(box, LinearLayout.LayoutParams(px(560), -2))
        box.post { box.getChildAt(1)?.requestFocus() }
    }

    private fun ring(): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = px(18).toFloat()
        g.setStroke(px(3), Color.WHITE)
        return g
    }

    private fun makeCard(pkg: String): View {
        val pm = packageManager
        val label = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
        val icon: Drawable? = try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null }
        val banner: Drawable? = try { pm.getApplicationBanner(pkg) } catch (e: Exception) { null }

        val cell = LinearLayout(this)
        cell.orientation = LinearLayout.VERTICAL
        cell.clipChildren = false

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val small = ImageView(this)
        small.setImageDrawable(icon)
        head.addView(small, LinearLayout.LayoutParams(px(20), px(20)))
        val name = TextView(this)
        name.text = label
        name.textSize = 14f
        name.setTextColor(Color.WHITE)
        val nl = LinearLayout.LayoutParams(-2, -2)
        nl.marginStart = px(8)
        head.addView(name, nl)
        val hl = LinearLayout.LayoutParams(-2, -2)
        hl.bottomMargin = px(10)
        cell.addView(head, hl)

        val card = FrameLayout(this)
        card.tag = pkg
        card.isFocusable = true
        card.isClickable = true
        val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.rgb(62, 62, 72), Color.rgb(24, 24, 30)))
        bg.cornerRadius = px(18).toFloat()
        card.background = bg
        card.clipToOutline = true
        card.outlineProvider = roundOutlineProvider(px(18))
        val iv = ImageView(this)
        if (banner != null) {
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setImageDrawable(banner)
        } else {
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            iv.setPadding(px(70), px(30), px(70), px(30))
            iv.setImageDrawable(icon)
        }
        card.addView(iv, FrameLayout.LayoutParams(-1, -1))
        card.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.1f else 1f).scaleY(if (has) 1.1f else 1f).setDuration(130).start()
            card.foreground = if (has) ring() else null
        }
        card.setOnClickListener {
            Ui.launchApp(this, pkg)
            finish()
        }
        cell.addView(card, LinearLayout.LayoutParams(px(280), px(158)))

        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.setMargins(px(16), 0, px(16), 0)
        cell.layoutParams = lp
        return cell
    }

    private fun makeCloseAll(): View {
        val cell = LinearLayout(this)
        cell.orientation = LinearLayout.VERTICAL
        cell.gravity = Gravity.CENTER_HORIZONTAL
        val btn = ImageView(this)
        btn.setImageResource(android.R.drawable.ic_menu_delete)
        btn.setColorFilter(Color.WHITE)
        btn.setPadding(px(16), px(16), px(16), px(16))
        btn.isFocusable = true
        btn.isClickable = true
        val cb = GradientDrawable()
        cb.shape = GradientDrawable.OVAL
        cb.setColor(Color.argb(70, 255, 255, 255))
        btn.background = cb
        btn.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.15f else 1f).scaleY(if (has) 1.15f else 1f).setDuration(130).start()
        }
        btn.setOnClickListener { closeAll() }
        cell.addView(btn, LinearLayout.LayoutParams(px(64), px(64)))
        val t = TextView(this)
        t.text = "Close All"
        t.textSize = 13f
        t.setTextColor(Color.WHITE)
        val tl = LinearLayout.LayoutParams(-2, -2)
        tl.topMargin = px(8)
        cell.addView(t, tl)
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.setMargins(px(30), px(26), px(16), 0)
        cell.layoutParams = lp
        return cell
    }

    private fun killApp(pkg: String) {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        try {
            am.killBackgroundProcesses(pkg)
        } catch (e: Exception) {
        }
        getSharedPreferences("launcher", Context.MODE_PRIVATE).edit()
            .putLong("closed_$pkg", System.currentTimeMillis()).apply()
    }

    private fun closeCard(card: View) {
        val pkg = card.tag as? String ?: return
        val cell = card.parent as? View ?: return
        val idx = row.indexOfChild(cell)
        killApp(pkg)
        cell.animate().translationY(-px(220).toFloat()).alpha(0f).setDuration(260).withEndAction {
            row.removeView(cell)
            if (row.childCount > 1) {
                row.getChildAt(minOf(idx, row.childCount - 1))?.requestFocus()
            } else {
                buildCards()
            }
            handler.postDelayed({ updateRam() }, 700)
        }.start()
    }

    private fun closeAll() {
        for (i in 0 until row.childCount) {
            val cell = row.getChildAt(i)
            val card = (cell as? LinearLayout)?.getChildAt(1)
            val pkg = card?.tag as? String
            if (pkg != null) {
                killApp(pkg)
                cell.animate().translationY(-px(220).toFloat()).alpha(0f).setDuration(260).start()
            }
        }
        handler.postDelayed({
            buildCards()
            updateRam()
        }, 450)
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
