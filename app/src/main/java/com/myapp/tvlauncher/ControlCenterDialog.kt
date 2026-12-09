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

    private enum class CcIcon {
        CLOCK, WIFI, BLUETOOTH, INPUT, SETTINGS, MIC, CAST, BRIGHTNESS, TV
    }

    private class VectorBadge(ctx: Context, private val kind: CcIcon) : View(ctx) {
        var iconTint: Int = Color.WHITE
            set(value) {
                field = value
                invalidate()
            }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(w, h) * 0.36f
            paint.color = iconTint
            paint.strokeWidth = maxOf(2f, minOf(w, h) * 0.075f)

            when (kind) {
                CcIcon.CLOCK -> {
                    canvas.drawCircle(cx, cy, r, paint)
                    canvas.drawLine(cx, cy, cx, cy - r * 0.58f, paint)
                    canvas.drawLine(cx, cy, cx + r * 0.45f, cy + r * 0.15f, paint)
                }
                CcIcon.WIFI -> {
                    for (i in 0..2) {
                        val rad = r * (0.42f + i * 0.32f)
                        canvas.drawArc(cx - rad, cy - rad * 0.5f, cx + rad, cy + rad * 1.5f, 215f, 110f, false, paint)
                    }
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy + r * 0.55f, r * 0.12f, paint)
                    paint.style = Paint.Style.STROKE
                }
                CcIcon.BLUETOOTH -> {
                    val p = Path()
                    p.moveTo(cx - r * 0.35f, cy - r * 0.45f)
                    p.lineTo(cx + r * 0.35f, cy + r * 0.25f)
                    p.lineTo(cx, cy + r * 0.85f)
                    p.lineTo(cx, cy - r * 0.85f)
                    p.lineTo(cx + r * 0.35f, cy - r * 0.25f)
                    p.lineTo(cx - r * 0.35f, cy + r * 0.45f)
                    canvas.drawPath(p, paint)
                }
                CcIcon.INPUT -> {
                    val box = Path()
                    box.moveTo(cx - r * 0.1f, cy - r * 0.72f)
                    box.lineTo(cx + r * 0.72f, cy - r * 0.72f)
                    box.lineTo(cx + r * 0.72f, cy + r * 0.72f)
                    box.lineTo(cx - r * 0.1f, cy + r * 0.72f)
                    canvas.drawPath(box, paint)
                    canvas.drawLine(cx - r * 0.82f, cy, cx + r * 0.25f, cy, paint)
                    canvas.drawLine(cx - r * 0.05f, cy - r * 0.32f, cx + r * 0.25f, cy, paint)
                    canvas.drawLine(cx - r * 0.05f, cy + r * 0.32f, cx + r * 0.25f, cy, paint)
                }
                CcIcon.SETTINGS -> {
                    canvas.drawCircle(cx, cy, r * 0.34f, paint)
                    canvas.drawCircle(cx, cy, r * 0.72f, paint)
                    for (k in 0 until 6) {
                        val ang = Math.toRadians((k * 60).toDouble())
                        val x1 = cx + cos(ang).toFloat() * r * 0.72f
                        val y1 = cy + sin(ang).toFloat() * r * 0.72f
                        val x2 = cx + cos(ang).toFloat() * r * 0.98f
                        val y2 = cy + sin(ang).toFloat() * r * 0.98f
                        canvas.drawLine(x1, y1, x2, y2, paint)
                    }
                }
                CcIcon.MIC -> {
                    val left = cx - r * 0.28f
                    val top = cy - r * 0.75f
                    val right = cx + r * 0.28f
                    val bottom = cy + r * 0.12f
                    canvas.drawRoundRect(left, top, right, bottom, r * 0.28f, r * 0.28f, paint)
                    canvas.drawArc(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 0.45f, 10f, 160f, false, paint)
                    canvas.drawLine(cx, cy + r * 0.45f, cx, cy + r * 0.85f, paint)
                }
                CcIcon.CAST -> {
                    for (i in 1..3) {
                        val rad = r * (0.26f * i)
                        canvas.drawArc(cx - rad, cy - rad, cx + rad, cy + rad, 200f, 140f, false, paint)
                    }
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy + r * 0.55f, r * 0.14f, paint)
                    paint.style = Paint.Style.STROKE
                }
                CcIcon.BRIGHTNESS -> {
                    canvas.drawCircle(cx, cy, r * 0.42f, paint)
                    for (k in 0 until 8) {
                        val ang = Math.toRadians((k * 45).toDouble())
                        val x1 = cx + cos(ang).toFloat() * r * 0.65f
                        val y1 = cy + sin(ang).toFloat() * r * 0.65f
                        val x2 = cx + cos(ang).toFloat() * r * 0.95f
                        val y2 = cy + sin(ang).toFloat() * r * 0.95f
                        canvas.drawLine(x1, y1, x2, y2, paint)
                    }
                }
                CcIcon.TV -> {
                    canvas.drawRoundRect(cx - r * 0.85f, cy - r * 0.58f, cx + r * 0.85f, cy + r * 0.42f, r * 0.15f, r * 0.15f, paint)
                    canvas.drawLine(cx - r * 0.35f, cy + r * 0.72f, cx + r * 0.35f, cy + r * 0.72f, paint)
                }
            }
        }
    }

    private fun wifiLabel(ctx: Context): Pair<String, Boolean> {
        return try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wm.isWifiEnabled) return Pair("Off", false)
            @Suppress("DEPRECATION")
            val ssid = wm.connectionInfo?.ssid?.trim('"')
            if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") Pair(ssid, true) else Pair("Connected", true)
        } catch (_: Exception) {
            Pair("Wi-Fi", true)
        }
    }

    @Suppress("DEPRECATION")
    private fun btLabel(): Pair<String, Boolean> {
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            if (adapter != null && adapter.isEnabled) Pair("On", true) else Pair("Off", false)
        } catch (_: Exception) {
            Pair("Bluetooth", false)
        }
    }

    private fun pillBg(focused: Boolean, radiusDp: Int, ctx: Context): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = ctx.px(radiusDp).toFloat()
            if (focused) {
                setColor(Color.argb(248, 245, 245, 248))
                setStroke(ctx.px(2), Color.WHITE)
            } else {
                setColor(Color.argb(125, 42, 44, 52))
                setStroke(ctx.px(1), Color.argb(75, 255, 255, 255))
            }
        }
    }

    private fun openSafe(act: Activity, vararg intents: Intent, fallbackMsg: String) {
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                act.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        Toast.makeText(act, fallbackMsg, Toast.LENGTH_SHORT).show()
    }

    fun show(act: Activity) {
        val dialog = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(165, 10, 12, 18))
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }

        val panel = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { /* consume inside click */ }
            val bg = GradientDrawable().apply {
                cornerRadius = act.px(28).toFloat()
                setColor(Color.argb(215, 22, 24, 32))
                setStroke(act.px(1), Color.argb(85, 255, 255, 255))
            }
            background = bg
            setPadding(act.px(22), act.px(18), act.px(22), act.px(20))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, act.px(28).toFloat())
                }
            }
            clipToOutline = true
        }

        // Top bar: Time left, status/profile chips right
        val topBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val timeTv = TextView(act).apply {
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        val handler = Handler(Looper.getMainLooper())
        val clockTick = object : Runnable {
            override fun run() {
                timeTv.text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                handler.postDelayed(this, 1000L)
            }
        }
        handler.post(clockTick)
        dialog.setOnDismissListener { handler.removeCallbacks(clockTick) }

        topBar.addView(timeTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val avatars = listOf("🦊", "🐼", "🐯", "🦁", "🐸", "🐨", "🐙", "🦄", "🐶", "🐱")
        val avIdx = prefs.getInt("profile_avatar", 0).coerceIn(0, avatars.lastIndex)

        val avatarChip = TextView(act).apply {
            text = avatars[avIdx]
            textSize = 15f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(58, 130, 246))
            }
        }
        topBar.addView(avatarChip, LinearLayout.LayoutParams(act.px(32), act.px(32)))

        panel.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = act.px(14)
        })

        // Main upper grid: Left big StandBy card + Right Wi-Fi & Bluetooth stacked cards
        val topGrid = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val standbyCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            val icon = VectorBadge(act, CcIcon.CLOCK)
            val label = TextView(act).apply {
                text = "StandBy"
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
            }
            addView(icon, LinearLayout.LayoutParams(act.px(44), act.px(44)).apply {
                bottomMargin = act.px(8)
            })
            addView(label)

            fun style(focused: Boolean) {
                background = pillBg(focused, 22, act)
                icon.iconTint = if (focused) Color.rgb(18, 20, 26) else Color.WHITE
                label.setTextColor(if (focused) Color.rgb(18, 20, 26) else Color.WHITE)
                animate().scaleX(if (focused) 1.04f else 1f).scaleY(if (focused) 1.04f else 1f).setDuration(120).start()
            }
            style(false)
            setOnFocusChangeListener { _, has -> style(has) }
            setOnClickListener {
                dialog.dismiss()
                Toast.makeText(act, "StandBy mode", Toast.LENGTH_SHORT).show()
            }
        }
        topGrid.addView(standbyCard, LinearLayout.LayoutParams(0, act.px(164), 1f).apply {
            marginEnd = act.px(10)
        })

        val rightStack = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun makeStatusTile(kind: CcIcon, title: String, subtitle: String, onClick: () -> Unit): View {
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isClickable = true
                setPadding(act.px(16), act.px(10), act.px(16), act.px(10))
            }
            val ic = VectorBadge(act, kind)
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val t1 = TextView(act).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            val t2 = TextView(act).apply {
                text = subtitle
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            col.addView(t1)
            col.addView(t2)
            box.addView(ic, LinearLayout.LayoutParams(act.px(32), act.px(32)).apply {
                marginEnd = act.px(12)
            })
            box.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            fun paint(focused: Boolean) {
                box.background = pillBg(focused, 20, act)
                val fg = if (focused) Color.rgb(18, 20, 26) else Color.WHITE
                val subFg = if (focused) Color.argb(175, 18, 20, 26) else Color.argb(165, 255, 255, 255)
                ic.iconTint = fg
                t1.setTextColor(fg)
                t2.setTextColor(subFg)
                box.animate().scaleX(if (focused) 1.03f else 1f).scaleY(if (focused) 1.03f else 1f).setDuration(120).start()
            }
            paint(false)
            box.setOnFocusChangeListener { _, has -> paint(has) }
            box.setOnClickListener { onClick() }
            return box
        }

        val (wSub, _) = wifiLabel(act)
        val wifiTile = makeStatusTile(CcIcon.WIFI, "Wi-Fi", wSub) {
            openSafe(
                act,
                Intent(Settings.ACTION_WIFI_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
                fallbackMsg = "Wi-Fi settings unavailable"
            )
        }
        rightStack.addView(wifiTile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = act.px(10)
        })

        val (bSub, _) = btLabel()
        val btTile = makeStatusTile(CcIcon.BLUETOOTH, "Bluetooth", bSub) {
            openSafe(
                act,
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
                fallbackMsg = "Bluetooth settings unavailable"
            )
        }
        rightStack.addView(btTile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        topGrid.addView(rightStack, LinearLayout.LayoutParams(0, act.px(164), 1.15f))
        panel.addView(topGrid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = act.px(10)
        })

        // Middle row: Inputs + Settings pills
        val midRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun makeWidePill(kind: CcIcon, title: String, onClick: () -> Unit): View {
            val pill = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isClickable = true
                setPadding(act.px(16), act.px(12), act.px(16), act.px(12))
            }
            val ic = VectorBadge(act, kind)
            val tv = TextView(act).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            pill.addView(ic, LinearLayout.LayoutParams(act.px(28), act.px(28)).apply {
                marginEnd = act.px(10)
            })
            pill.addView(tv)

            fun paint(focused: Boolean) {
                pill.background = pillBg(focused, 20, act)
                val fg = if (focused) Color.rgb(18, 20, 26) else Color.WHITE
                ic.iconTint = fg
                tv.setTextColor(fg)
                pill.animate().scaleX(if (focused) 1.03f else 1f).scaleY(if (focused) 1.03f else 1f).setDuration(120).start()
            }
            paint(false)
            pill.setOnFocusChangeListener { _, has -> paint(has) }
            pill.setOnClickListener { onClick() }
            return pill
        }

        val inputsPill = makeWidePill(CcIcon.INPUT, "Inputs") {
            openSafe(
                act,
                Intent("android.settings.TV_INPUT_SETTINGS"),
                Intent(Settings.ACTION_SETTINGS),
                fallbackMsg = "Inputs menu unavailable"
            )
        }
        midRow.addView(inputsPill, LinearLayout.LayoutParams(0, act.px(54), 1f).apply {
            marginEnd = act.px(10)
        })

        val settingsPill = makeWidePill(CcIcon.SETTINGS, "Settings") {
            dialog.dismiss()
            openSafe(
                act,
                Intent(Settings.ACTION_SETTINGS),
                fallbackMsg = "Settings unavailable"
            )
        }
        midRow.addView(settingsPill, LinearLayout.LayoutParams(0, act.px(54), 1f))

        panel.addView(midRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = act.px(12)
        })

        // Bottom row: 4 circular icon controls (Mic, Cast, Brightness, TV)
        val bottomRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fun makeCircleBtn(kind: CcIcon, desc: String, onClick: () -> Unit): View {
            val btn = FrameLayout(act).apply {
                isFocusable = true
                isClickable = true
            }
            val ic = VectorBadge(act, kind)
            btn.addView(ic, FrameLayout.LayoutParams(act.px(26), act.px(26), Gravity.CENTER))

            fun paint(focused: Boolean) {
                btn.background = pillBg(focused, 999, act)
                ic.iconTint = if (focused) Color.rgb(18, 20, 26) else Color.WHITE
                btn.animate().scaleX(if (focused) 1.12f else 1f).scaleY(if (focused) 1.12f else 1f).setDuration(120).start()
            }
            paint(false)
            btn.setOnFocusChangeListener { _, has -> paint(has) }
            btn.setOnClickListener {
                Toast.makeText(act, desc, Toast.LENGTH_SHORT).show()
                onClick()
            }
            return btn
        }

        val circleSpecs = listOf(
            Triple(CcIcon.MIC, "Voice Search") {
                openSafe(act, Intent(Intent.ACTION_VOICE_COMMAND), Intent(Intent.ACTION_SEARCH), fallbackMsg = "Voice search unavailable")
            },
            Triple(CcIcon.CAST, "Cast / Display") {
                openSafe(act, Intent(Settings.ACTION_CAST_SETTINGS), Intent(Settings.ACTION_DISPLAY_SETTINGS), fallbackMsg = "Cast settings unavailable")
            },
            Triple(CcIcon.BRIGHTNESS, "Display & Sound") {
                openSafe(act, Intent(Settings.ACTION_DISPLAY_SETTINGS), Intent(Settings.ACTION_SETTINGS), fallbackMsg = "Display settings unavailable")
            },
            Triple(CcIcon.TV, "TV Settings") {
                openSafe(act, Intent(Settings.ACTION_SETTINGS), fallbackMsg = "Settings unavailable")
            }
        )

        circleSpecs.forEachIndexed { idx, (kind, desc, action) ->
            val b = makeCircleBtn(kind, desc, action)
            val lp = LinearLayout.LayoutParams(act.px(54), act.px(54))
            if (idx < circleSpecs.lastIndex) lp.marginEnd = act.px(16)
            bottomRow.addView(b, lp)
        }

        panel.addView(bottomRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val panelW = minOf((act.resources.displayMetrics.widthPixels * 0.42f).toInt(), act.px(440))
        root.addView(panel, FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
        standbyCard.requestFocus()
    }
}
