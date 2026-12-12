package com.myapp.tvlauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.view.animation.AnimationUtils
import android.view.animation.LayoutAnimationController
import android.view.animation.DecelerateInterpolator

class RecentsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var recycler: RecyclerView
    private val recentPkgs = ArrayList<String>()

    private fun px(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(175, 12, 16, 26))
            setPadding(px(28), px(22), px(28), px(20))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Recent Apps"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (prefs.getBoolean("recents_ram", true)) {
            val ram = TextView(this).apply {
                text = "RAM Active"
                textSize = 13f
                setTextColor(Color.argb(180, 220, 230, 245))
            }
            top.addView(ram)
        }
        root.addView(top)

        recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@RecentsActivity, LinearLayoutManager.HORIZONTAL, false)
            clipToPadding = false
            setPadding(0, px(16), 0, px(16))
        }

        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val closeAll = TextView(this).apply {
            text = "Clear All"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setPadding(px(14), px(10), px(14), px(10))
            background = GradientDrawable().apply {
                cornerRadius = px(18).toFloat()
                setColor(Color.argb(90, 255, 255, 255))
                setStroke(px(1), Color.argb(120, 255, 255, 255))
            }
            setOnClickListener {
                clearAllRecents()
            }
        }

        midRow.addView(recycler, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = px(12)
        })
        midRow.addView(closeAll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(midRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val hint = TextView(this).apply {
            text = "Press Up (or long-press) on an app to close it"
            textSize = 12f
            setTextColor(Color.argb(165, 210, 220, 235))
            gravity = Gravity.CENTER
        }
        root.addView(hint)

        setContentView(root)
        loadRecents()
    }

    private fun removeRecentAt(position: Int) {
        if (position !in recentPkgs.indices) return
        val pkg = recentPkgs[position]
        RecentLog.remove(this, pkg)
        recentPkgs.removeAt(position)
        recycler.adapter?.notifyItemRemoved(position)
    }

    private fun clearAllRecents() {
        RecentLog.clear(this)
        recentPkgs.clear()
        recycler.adapter?.notifyDataSetChanged()
    }

    private fun loadRecents() {
        recentPkgs.clear()
        recentPkgs.addAll(RecentLog.list(this))

        recycler.layoutAnimation = LayoutAnimationController(
            android.view.animation.AnimationSet(true).apply {
                addAnimation(android.view.animation.AlphaAnimation(0f, 1f).apply { duration = 220 })
                addAnimation(android.view.animation.TranslateAnimation(0f, 0f, px(22).toFloat(), 0f).apply { duration = 260 })
                interpolator = DecelerateInterpolator()
            }, 0.08f
        )
        recycler.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val scale = when (prefs.getInt("recents_card", 1)) {
                    0 -> 0.85f
                    2 -> 1.15f
                    else -> 1.0f
                }
                val cardW = (px(210) * scale).toInt()
                val cardH = (px(130) * scale).toInt()

                val box = LinearLayout(this@RecentsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = RecyclerView.LayoutParams(cardW + px(16), ViewGroup.LayoutParams.WRAP_CONTENT)
                    setPadding(px(8), px(8), px(8), px(8))
                }
                val label = TextView(this@RecentsActivity).apply {
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, 0, 0, px(6))
                }
                val card = FrameLayout(this@RecentsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(cardW, cardH)
                    isFocusable = true
                    isClickable = true
                    background = GradientDrawable().apply {
                        cornerRadius = px(16).toFloat()
                        setColor(Color.argb(95, 255, 255, 255))
                        setStroke(px(1), Color.argb(110, 255, 255, 255))
                    }
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, px(16).toFloat())
                        }
                    }
                }
                val iv = ImageView(this@RecentsActivity).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(8), px(8), px(8), px(8))
                }
                card.addView(iv, FrameLayout.LayoutParams(-1, -1))
                box.addView(label)
                box.addView(card)
                return object : RecyclerView.ViewHolder(box) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val pkg = recentPkgs[position]
                val box = holder.itemView as LinearLayout
                val label = box.getChildAt(0) as TextView
                val card = box.getChildAt(1) as FrameLayout
                val iv = card.getChildAt(0) as ImageView
                try {
                    val info = packageManager.getApplicationInfo(pkg, 0)
                    label.text = packageManager.getApplicationLabel(info).toString()
                    iv.setImageDrawable(packageManager.getApplicationIcon(info))
                } catch (_: Exception) {
                    label.text = pkg
                }
                card.setOnFocusChangeListener { view, focused ->
                    view.animate()
                        .scaleX(if (focused) 1.08f else 1f)
                        .scaleY(if (focused) 1.08f else 1f)
                        .translationZ(if (focused) px(8).toFloat() else 0f)
                        .setDuration(150)
                        .start()
                    view.foreground = if (focused) GradientDrawable().apply {
                        cornerRadius = px(16).toFloat()
                        setColor(Color.TRANSPARENT)
                        setStroke(px(2), Color.WHITE)
                    } else null
                }
                card.setOnClickListener {
                    packageManager.getLaunchIntentForPackage(pkg)?.let {
                        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(it)
                    }
                }
                card.setOnLongClickListener {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) removeRecentAt(pos)
                    true
                }
                card.setOnKeyListener { _, keyCode, event ->
                    if (event.action == android.view.KeyEvent.ACTION_DOWN &&
                        keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                        val pos = holder.bindingAdapterPosition
                        if (pos != RecyclerView.NO_POSITION) removeRecentAt(pos)
                        true
                    } else false
                }
            }

            override fun getItemCount(): Int = recentPkgs.size
        }
        recycler.scheduleLayoutAnimation()
    }
}
