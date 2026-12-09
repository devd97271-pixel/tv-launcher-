package com.myapp.tvlauncher

import android.app.Activity
import android.app.Dialog
import android.bluetooth.BluetoothAdapter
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
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

object ControlCenterDialog {

    private enum class IconKind {
        CLOCK, WIFI, BLUETOOTH, INPUT, SETTINGS, MIC, CAST, BRIGHTNESS, TV, TOGGLE
    }

    private class CcIconView(ctx: Context, private val kind: IconKind) : View(ctx) {
        var tintColor: Int = Color.WHITE
            set(value) {
                field = value
                invalidate()
            }

        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) * 0.36f
            p.color = tintColor
            p.strokeWidth = maxOf(2.2f, minOf(width, height) * 0.075f)

            when (kind) {
                IconKind.CLOCK -> {
                    canvas.drawCircle(cx, cy, r, p)
                    canvas.drawLine(cx, cy, cx, cy - r * 0.58f, p)
                    canvas.drawLine(cx, cy, cx + r * 0.46f, cy + r * 0.14f, p)
                }
                IconKind.WIFI -> {
                    for (i in 0..2) {
                        val rad = r * (0.42f + i * 0.32f)
                        canvas.drawArc(cx - rad, cy - rad * 0.45f, cx + rad, cy + rad * 1.55f, 215f, 110f, false, p)
                    }
                    p.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy + r * 0.56f, r * 0.12f, p)
                    p.style = Paint.Style.STROKE
                }
                IconKind.BLUETOOTH -> {
                    val path = Path().apply {
                        moveTo(cx - r * 0.35f, cy - r * 0.45f)
                        lineTo(cx + r * 0.35f, cy + r * 0.25f)
                        lineTo(cx, cy + r * 0.85f)
                        lineTo(cx, cy - r * 0.85f)
                        lineTo(cx + r * 0.35f, cy - r * 0.25f)
                        lineTo(cx - r * 0.35f, cy + r * 0.45f)
                    }
                    canvas.drawPath(path, p)
                }
                IconKind.INPUT -> {
                    val box = Path().apply {
                        moveTo(cx - r * 0.1f, cy - r * 0.72f)
                        lineTo(cx + r * 0.72f, cy - r * 0.72f)
                        lineTo(cx + r * 0.72f, cy + r * 0.72f)
                        lineTo(cx - r * 0.1f, cy + r * 0.72f)
                    }
                    canvas.drawPath(box, p)
                    canvas.drawLine(cx - r * 0.82f, cy, cx + r * 0.25f, cy, p)
                    canvas.drawLine(cx - r * 0.05f, cy - r * 0.32f, cx + r * 0.25f, cy, p)
                    canvas.drawLine(cx - r * 0.05f, cy + r * 0.32f, cx + r * 0.25f, cy, p)
                }
                IconKind.SETTINGS -> {
                    canvas.drawCircle(cx, cy, r * 0.32f, p)
                    canvas.drawCircle(cx, cy, r * 0.72f, p)
                    for (k in 0 until 6) {
                        val ang = Math.toRadians((k * 60).toDouble())
                        canvas.drawLine(
                            cx + cos(ang).toFloat() * r * 0.72f,
                            cy + sin(ang).toFloat() * r * 0.72f,
                            cx + cos(ang).toFloat() * r * 0.98f,
                            cy + sin(ang).toFloat() * r * 0.98f,
                            p
                        )
                    }
                }
                IconKind.MIC -> {
                    canvas.drawRoundRect(cx - r * 0.28f, cy - r * 0.75f, cx + r * 0.28f, cy + r * 0.12f, r * 0.28f, r * 0.28f, p)
                    canvas.drawArc(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 0.45f, 10f, 160f, false, p)
                    canvas.drawLine(cx, cy + r * 0.45f, cx, cy + r * 0.85f, p)
                }
                IconKind.CAST -> {
                    for (i in 1..3) {
                        val rad = r * (0.26f * i)
                        canvas.drawArc(cx - rad, cy - rad, cx + rad, cy + rad, 200f, 140f, false, p)
                    }
                    p.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy + r * 0.55f, r * 0.14f, p)
                    p.style = Paint.Style.STROKE
                }
                IconKind.BRIGHTNESS -> {
                    canvas.drawCircle(cx, cy, r * 0.40f, p)
                    for (k in 0 until 8) {
                        val ang = Math.toRadians((k * 45).toDouble())
                        canvas.drawLine(
                            cx + cos(ang).toFloat() * r * 0.65f,
                            cy + sin(ang).toFloat() * r * 0.65f,
                            cx + cos(ang).toFloat() * r * 0.95f,
                            cy + sin(ang).toFloat() * r * 0.95f,
                            p
                        )
                    }
                }
                IconKind.TV -> {
                    canvas.drawRoundRect(cx - r * 0.85f, cy - r * 0.58f, cx + r * 0.85f, cy + r * 0.42f, r * 0.15f, r * 0.15f, p)
                    canvas.drawLine(cx - r * 0.35f, cy + r * 0.72f, cx + r * 0.35f, cy + r * 0.72f, p)
                }
                IconKind.TOGGLE -> {
                    canvas.drawRoundRect(cx - r * 0.8f, cy - r * 0.45f, cx + r * 0.8f, cy + r * 0.45f, r * 0.45f, r * 0.45f, p)
                    p.style = Paint.Style.FILL
                    canvas.drawCircle(cx + r * 0.35f, cy, r * 0.25f, p)
                    p.style = Paint.Style.STROKE
                }
            }
        }
    }

    private fun wifiSub(ctx: Context): String {
        return try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wm.isWifiEnabled) return "Off"
            @Suppress("DEPRECATION")
            val ssid = wm.connectionInfo?.ssid?.trim('"')
            if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") ssid else "Connected"
        } catch (_: Exception) {
            "Wi-Fi"
        }
    }

    @Suppress("DEPRECATION")
    private fun btSub(): String {
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            if (adapter != null && adapter.isEnabled) "On" else "Off"
        } catch (_: Exception) {
            "Off"
        }
    }

    private fun glassTileBg(ctx: Context, focused: Boolean, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = ctx.px(radiusDp).toFloat()
            if (focused) {
                setColor(Color.argb(248, 245, 245, 248))
                setStroke(ctx.px(2), Color.WHITE)
            } else {
                setColor(Color.argb(72, 255, 255, 255))
                setStroke(ctx.px(1), Color.argb(95, 255, 255, 255))
            }
        }
    }

    private fun openIntent(act: Activity, vararg intents: Intent, fallback: String) {
        for (it in intents) {
            try {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                act.startActivity(it)
                return
            } catch (_: Exception) {
            }
        }
        Toast.makeText(act, fallback, Toast.LENGTH_SHORT).show()
    }

    fun show(
        act: Activity,
        onOpenLauncherSettings: (() -> Unit)? = null,
        onTriggerStandby: (() -> Unit)? = null
    ) {
        val dialog = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(115, 6, 8, 14))
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }

        val panel = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { }
            background = GradientDrawable().apply {
                cornerRadius = act.px(28).toFloat()
                setColor(Color.argb(118, 28, 32, 44))
                setStroke(act.px(1), Color.argb(115, 255, 255, 255))
            }
            setPadding(act.px(20), act.px(16), act.px(20), act.px(18))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, act.px(28).toFloat())
                }
            }
            clipToOutline = true
        }

        // Top row: Time left + 2 circular chips right
        val topBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val timeTv = TextView(act).apply {
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                timeTv.text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                handler.postDelayed(this, 1000L)
            }
        }
        handler.post(tick)
        dialog.setOnDismissListener { handler.removeCallbacks(tick) }

        topBar.addView(timeTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val quickBtn = FrameLayout(act).apply {
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(95, 255, 255, 255))
            }
            val iv = CcIconView(act, IconKind.TOGGLE)
            addView(iv, FrameLayout.LayoutParams(act.px(20), act.px(20), Gravity.CENTER))
            setOnFocusChangeListener { v, has ->
                v.scaleX = if (has) 1.1f else 1f
                v.scaleY = if (has) 1.1f else 1f
            }
            setOnClickListener {
                dialog.dismiss()
                if (onOpenLauncherSettings != null) {
                    onOpenLauncherSettings()
                } else {
                    openIntent(act, Intent(Settings.ACTION_DISPLAY_SETTINGS), Intent(Settings.ACTION_SETTINGS), fallback = "Settings unavailable")
                }
            }
        }
        topBar.addView(quickBtn, LinearLayout.LayoutParams(act.px(32), act.px(32)).apply {
            marginEnd = act.px(8)
        })

        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val avatars = listOf("🦊", "🐼", "🐯", "🦁", "🐸", "🐨", "🐙", "🦄", "🐶", "🐱")
        val avIdx = prefs.getInt("profile_avatar", 0).coerceIn(0, avatars.lastIndex)

        val avatarBtn = TextView(act).apply {
            text = avatars[avIdx]
            textSize = 15f
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(58, 130, 246))
            }
            setOnFocusChangeListener { v, has ->
                v.scaleX = if (has) 1.1f else 1f
                v.scaleY = if (has) 1.1f else 1f
            }
            setOnClickListener {
                dialog.dismiss()
                if (onOpenLauncherSettings != null) {
                    onOpenLauncherSettings()
                } else {
                    openIntent(act, Intent(Settings.ACTION_SETTINGS), fallback = "Settings unavailable")
                }
            }
        }
        topBar.addView(avatarBtn, LinearLayout.LayoutParams(act.px(32), act.px(32)))

        panel.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = act.px(12)
        })

        // Upper section: StandBy square left + Wi-Fi & Bluetooth right
        val upper = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val standbyBox = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            val icon = CcIconView(act, IconKind.CLOCK)
            val txt = TextView(act).apply {
                text = "StandBy"
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
            }
            addView(icon, LinearLayout.LayoutParams(act.px(44), act.px(44)).apply {
                bottomMargin = act.px(8)
            })
            addView(txt)

            fun style(has: Boolean) {
                background = glassTileBg(act, has, 22)
                val fg = if (has) Color.rgb(18, 20, 26) else Color.WHITE
                icon.tintColor = fg
                txt.setTextColor(fg)
                animate().scaleX(if (has) 1.03f else 1f).scaleY(if (has) 1.03f else 1f).setDuration(120).start()
            }
            style(false)
            setOnFocusChangeListener { _, has -> style(has) }
            setOnClickListener {
                dialog.dismiss()
                if (onTriggerStandby != null) {
                    onTriggerStandby()
                } else {
                    Toast.makeText(act, "StandBy triggered", Toast.LENGTH_SHORT).show()
                }
            }
        }
        upper.addView(standbyBox, LinearLayout.LayoutParams(0, act.px(164), 1f).apply {
            marginEnd = act.px(10)
        })

        val rightCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun makeInfoTile(kind: IconKind, title: String, sub: String, onClick: () -> Unit): View {
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isClickable = true
                setPadding(act.px(14), act.px(8), act.px(14), act.px(8))
            }
            val ic = CcIconView(act, kind)
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val t1 = TextView(act).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            val t2 = TextView(act).apply {
                text = sub
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            col.addView(t1)
            col.addView(t2)
            box.addView(ic, LinearLayout.LayoutParams(act.px(30), act.px(30)).apply {
                marginEnd = act.px(10)
            })
            box.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            fun style(has: Boolean) {
                box.background = glassTileBg(act, has, 20)
                val fg = if (has) Color.rgb(18, 20, 26) else Color.WHITE
                val sf = if (has) Color.argb(175, 18, 20, 26) else Color.argb(165, 255, 255, 255)
                ic.tintColor = fg
                t1.setTextColor(fg)
                t2.setTextColor(sf)
                box.animate().scaleX(if (has) 1.03f else 1f).scaleY(if (has) 1.03f else 1f).setDuration(120).start()
            }
            style(false)
            box.setOnFocusChangeListener { _, has -> style(has) }
            box.setOnClickListener { onClick() }
            return box
        }

        val wifiTile = makeInfoTile(IconKind.WIFI, "Wi-Fi", wifiSub(act)) {
            openIntent(act, Intent(Settings.ACTION_WIFI_SETTINGS), Intent(Settings.ACTION_SETTINGS), fallback = "Wi-Fi settings unavailable")
        }
        rightCol.addView(wifiTile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = act.px(10)
        })

        val btTile = makeInfoTile(IconKind.BLUETOOTH, "Bluetooth", btSub()) {
            openIntent(act, Intent(Settings.ACTION_BLUETOOTH_SETTINGS), Intent(Settings.ACTION_SETTINGS), fallback = "Bluetooth settings unavailable")
        }
        rightCol.addView(btTile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        upper.addView(rightCol, LinearLayout.LayoutParams(0, act.px(164), 1.15f))
        panel.addView(upper, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = act.px(10)
        })

        // Middle pills: Inputs + Launcher Settings
        val midRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun makePill(kind: IconKind, title: String, onClick: () -> Unit): View {
            val pill = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isClickable = true
                setPadding(act.px(14), act.px(10), act.px(14), act.px(10))
            }
            val ic = CcIconView(act, kind)
            val tv = TextView(act).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            pill.addView(ic, LinearLayout.LayoutParams(act.px(26), act.px(26)).apply {
                marginEnd = act.px(8)
            })
            pill.addView(tv)

            fun style(has: Boolean) {
                pill.background = glassTileBg(act, has, 20)
                val fg = if (has) Color.rgb(18, 20, 26) else Color.WHITE
                ic.tintColor = fg
                tv.setTextColor(fg)
                pill.animate().scaleX(if (has) 1.03f else 1f).scaleY(if (has) 1.03f else 1f).setDuration(120).start()
            }
            style(false)
            pill.setOnFocusChangeListener { _, has -> style(has) }
            pill.setOnClickListener { onClick() }
            return pill
        }

        val inputsBtn = makePill(IconKind.INPUT, "Inputs") {
            openIntent(act, Intent("android.settings.TV_INPUT_SETTINGS"), Intent(Settings.ACTION_SETTINGS), fallback = "Inputs unavailable")
        }
        midRow.addView(inputsBtn, LinearLayout.LayoutParams(0, act.px(52), 1f).apply {
            marginEnd = act.px(10)
        })

        val settingsBtn = makePill(IconKind.SETTINGS, "Settings") {
            dialog.dismiss()
            if (onOpenLauncherSettings != null) {
                onOpenLauncherSettings()
            } else {
                openIntent(act, Intent(Settings.ACTION_SETTINGS), fallback = "Settings unavailable")
            }
        }
        midRow.addView(settingsBtn, LinearLayout.LayoutParams(0, act.px(52), 1f))

        panel.addView(midRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = act.px(12)
        })

        // Bottom 4 round icon buttons
        val bottomRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fun makeCircle(kind: IconKind, onClick: () -> Unit): View {
            val btn = FrameLayout(act).apply {
                isFocusable = true
                isClickable = true
            }
            val ic = CcIconView(act, kind)
            btn.addView(ic, FrameLayout.LayoutParams(act.px(24), act.px(24), Gravity.CENTER))

            fun style(has: Boolean) {
                btn.background = glassTileBg(act, has, 999)
                ic.tintColor = if (has) Color.rgb(18, 20, 26) else Color.WHITE
                btn.animate().scaleX(if (has) 1.12f else 1f).scaleY(if (has) 1.12f else 1f).setDuration(120).start()
            }
            style(false)
            btn.setOnFocusChangeListener { _, has -> style(has) }
            btn.setOnClickListener { onClick() }
            return btn
        }

        val bottomActions = listOf(
            IconKind.MIC to { openIntent(act, Intent(Intent.ACTION_VOICE_COMMAND), Intent(Intent.ACTION_SEARCH), fallback = "Voice unavailable") },
            IconKind.CAST to { openIntent(act, Intent(Settings.ACTION_CAST_SETTINGS), Intent(Settings.ACTION_DISPLAY_SETTINGS), fallback = "Cast unavailable") },
            IconKind.BRIGHTNESS to { openIntent(act, Intent(Settings.ACTION_DISPLAY_SETTINGS), Intent(Settings.ACTION_SETTINGS), fallback = "Display settings unavailable") },
            IconKind.TV to { openIntent(act, Intent(Settings.ACTION_SETTINGS), fallback = "TV settings unavailable") }
        )

        bottomActions.forEachIndexed { i, (kind, actBlock) ->
            val b = makeCircle(kind, actBlock)
            val lp = LinearLayout.LayoutParams(act.px(52), act.px(52))
            if (i < bottomActions.lastIndex) lp.marginEnd = act.px(16)
            bottomRow.addView(b, lp)
        }

        panel.addView(bottomRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val panelW = minOf((act.resources.displayMetrics.widthPixels * 0.44f).toInt(), act.px(440))
        root.addView(panel, FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = act.px(28)
        })

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
        standbyBox.requestFocus()
    }
}
