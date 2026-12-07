package com.myapp.tvlauncher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class RemapActivity : Activity() {

    private lateinit var list: LinearLayout
    private lateinit var overlay: FrameLayout
    private val rows = ArrayList<View>()
    private var capturing = false
    private var focusIdx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.argb(238, 8, 8, 14)))

        val root = FrameLayout(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(30), px(40), px(30), px(24))

        val title = TextView(this)
        title.text = "Button Remap"
        title.textSize = 34f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        col.addView(title, LinearLayout.LayoutParams(-1, -2))

        val sub = TextView(this)
        sub.text = "Pick a remote button and choose what it does on the home screen."
        sub.textSize = 14f
        sub.setTextColor(Color.argb(150, 255, 255, 255))
        sub.gravity = Gravity.CENTER
        val sl = LinearLayout.LayoutParams(-1, -2)
        sl.topMargin = px(6)
        sl.bottomMargin = px(22)
        col.addView(sub, sl)

        val sv = ScrollView(this)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        sv.addView(list)
        col.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        val w = (resources.displayMetrics.widthPixels * 0.5f).toInt()
        root.addView(col, FrameLayout.LayoutParams(w, -1, Gravity.CENTER_HORIZONTAL))

        // "Press the remote button you want..." pill
        overlay = FrameLayout(this)
        overlay.visibility = View.GONE
        overlay.isClickable = true
        overlay.setBackgroundColor(Color.argb(150, 0, 0, 0))
        val pill = LinearLayout(this)
        pill.orientation = LinearLayout.HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(px(24), px(14), px(24), px(14))
        val pb = GradientDrawable()
        pb.cornerRadius = px(28).toFloat()
        pb.setColor(Color.argb(248, 250, 250, 252))
        pill.background = pb
        val pt = TextView(this)
        pt.text = "Press the remote button you want\u2026"
        pt.textSize = 18f
        pt.setTextColor(Color.rgb(20, 20, 24))
        pill.addView(pt)
        val pc = TextView(this)
        pc.text = "Back to cancel"
        pc.textSize = 13f
        pc.setTextColor(Color.argb(150, 20, 20, 24))
        val pcl = LinearLayout.LayoutParams(-2, -2)
        pcl.marginStart = px(18)
        pill.addView(pc, pcl)
        overlay.addView(pill, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)
        renderList()
    }

    private fun addRow(title: String, sub: String?, value: String?, onClick: () -> Unit) {
        val idx = rows.size
        val v = optionRow(this, title, sub, value, false) {
            focusIdx = idx
            onClick()
        }
        rows.add(v)
        list.addView(v)
    }

    private fun renderList() {
        list.removeAllViews()
        rows.clear()
        addRow("Add button", "Press a remote button, then choose what it does", null) { startCapture() }
        for ((code, action) in Remap.all(this)) {
            addRow(Remap.keyLabel(code), null, Remap.label(this, action)) { editMapping(code) }
        }
        list.post {
            if (rows.isNotEmpty()) rows[focusIdx.coerceIn(0, rows.size - 1)].requestFocus()
        }
    }

    private fun startCapture() {
        capturing = true
        overlay.visibility = View.VISIBLE
    }

    private fun stopCapture() {
        capturing = false
        overlay.visibility = View.GONE
    }

    private fun isReserved(c: Int): Boolean = when (c) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER -> true
        else -> false
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (capturing) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                val c = e.keyCode
                if (c == KeyEvent.KEYCODE_BACK) {
                    stopCapture()
                } else if (isReserved(c)) {
                    Toast.makeText(this, "This key is used for navigation or volume", Toast.LENGTH_SHORT).show()
                } else {
                    stopCapture()
                    chooseAction(c)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    private fun chooseAction(code: Int) {
        val items = ArrayList<MenuItem>()
        items.add(MenuItem("Play / Pause") { save(code, "playpause") })
        items.add(MenuItem("Mute") { save(code, "mute") })
        items.add(MenuItem("Settings") { save(code, "settings") })
        items.add(MenuItem("Recent Apps") { save(code, "recents") })
        items.add(MenuItem("Nothing") { save(code, "nothing") })
        for ((pkg, label) in Ui.apps(this)) {
            items.add(MenuItem("Open $label") { save(code, "app:$pkg") })
        }
        glassMenu(this, Remap.keyLabel(code), items)
    }

    private fun save(code: Int, action: String) {
        Remap.set(this, code, action)
        Toast.makeText(this, "${Remap.keyLabel(code)}: ${Remap.label(this, action)}", Toast.LENGTH_SHORT).show()
        renderList()
    }

    private fun editMapping(code: Int) {
        val items = ArrayList<MenuItem>()
        items.add(MenuItem("Change action") { chooseAction(code) })
        items.add(MenuItem("Remove", true) {
            Remap.set(this, code, null)
            renderList()
        })
        glassMenu(this, Remap.keyLabel(code), items)
    }
}
