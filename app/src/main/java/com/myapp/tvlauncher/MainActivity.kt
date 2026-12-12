package com.myapp.tvlauncher

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.LruCache
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.VideoView
import android.media.MediaPlayer
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

data class AppItem(val pkg: String, val label: String, val banner: Drawable?, val icon: Drawable?)

class Tile(val root: FrameLayout, val iv: ImageView, val cell: View, val caption: TextView?)

class VH(val tile: Tile) : RecyclerView.ViewHolder(tile.cell)

class MenuItem(val text: String, val danger: Boolean = false, val action: () -> Unit)

class SRow(
    val title: String,
    val color: Int,
    val value: () -> String = { "" },
    val toggle: (() -> Boolean)? = null,
    val onClick: () -> Unit = {},
    val icon: String? = null
)

class SPage(val title: String, val header: (() -> View)? = null, val rows: () -> List<SRow>)

class ChevronView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = height * 0.14f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = Color.argb(210, 255, 255, 255)
        val path = Path()
        path.moveTo(width * 0.1f, height * 0.85f)
        path.lineTo(width * 0.5f, height * 0.15f)
        path.lineTo(width * 0.9f, height * 0.85f)
        canvas.drawPath(path, p)
    }
}

class MainActivity : Activity() {

    companion object {
        var firedThisProcess = false
        const val REQ_ICON = 1
        const val REQ_WALL = 2
        const val REQ_SAVER = 3
        const val REQ_VIDEO_WALL = 4
        const val MAX_FAVS = 6
        const val DEFAULT_STYLE = 4
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var bar: TopBarHandle
    private lateinit var wallpaperView: ImageView
    private lateinit var videoWallpaperView: VideoView
    private lateinit var blurView: ImageView
    private lateinit var allBg: ImageView
    private lateinit var glassTint: View
    private lateinit var dockHolder: FrameLayout
    private lateinit var caretView: View
    private lateinit var homeRow: LinearLayout
    private lateinit var allAppsRecycler: RecyclerView
    private lateinit var settingsLayer: FrameLayout
    private lateinit var settingsTitle: TextView
    private lateinit var settingsHeader: FrameLayout
    private lateinit var settingsList: LinearLayout
    private lateinit var saverLayer: FrameLayout
    private lateinit var saverImage: ImageView
    private lateinit var saverClockHost: FrameLayout

    private val gridAdapter = GridAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private val iconCache = LruCache<String, Bitmap>(24)
    private val pageStack = ArrayList<SPage>()
    private var allItems: List<AppItem> = emptyList()
    private var wallBmp: Bitmap? = null
    private var blurredWallpaper: Bitmap? = null
    private var lastSig = ""
    private var pendingIconPkg: String? = null
    private var dialogs = 0
    private var resumed = false
    private var saverShowing = false
    private var saverIndex = 0
    private var settingsFocus = 0
    private var allMode = false
    private var movingPkg: String? = null

    private val fontNames = listOf("Thin", "Light", "Regular", "Medium", "Bold", "Black", "Condensed", "Serif", "Mono", "Casual", "Cursive", "Custom file")
    private val posNames = listOf("Center", "Bottom left", "Bottom right", "Top left", "Top right")
    private val styleNames = listOf("Digital", "Float", "Analogue", "Date", "Two Widgets")
    private val colorNames = listOf("White", "Teal", "Red", "Orange", "Blue", "Pink")
    private val colorValues = listOf(
        Color.rgb(255, 255, 255), Color.rgb(64, 224, 200), Color.rgb(255, 69, 58),
        Color.rgb(255, 159, 10), Color.rgb(10, 132, 255), Color.rgb(255, 105, 180)
    )
    private val glassNames = listOf("Dark", "Light", "Clear")
    private val sizeNames = listOf("Small", "Medium", "Large")
    private val idleValues = listOf(1, 3, 5, 10)
    private val idleLabels = listOf("1 minute", "3 minutes", "5 minutes", "10 minutes")

    private val autoRunnable = Runnable {
        prefs.getString("autostart", null)?.let { launchPackage(it) }
    }
    private val idleRunnable = Runnable { showScreensaver() }
    private val saverRunnable = object : Runnable {
        override fun run() {
            if (saverShowing) {
                nextSaverImage(false)
                handler.postDelayed(this, 20_000)
            }
        }
    }

    // swipe up on the dock opens All apps, swipe down closes it (for phones / touch)
    private val gestures by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || saverShowing || settingsLayer.visibility == View.VISIBLE) return false
                if (!allMode && velocityY < -900f && e1.y > dockHomeTop - dp(60)) {
                    enterAll()
                    return true
                }
                if (allMode && velocityY > 900f && !allAppsRecycler.canScrollVertically(-1)) {
                    exitAll()
                    return true
                }
                return false
            }
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private val realSize: Pair<Int, Int>
        get() {
            val m = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(m)
            return Pair(maxOf(m.widthPixels, m.heightPixels), minOf(m.widthPixels, m.heightPixels))
        }
    private val screenW: Int get() = realSize.first
    private val screenH: Int get() = realSize.second
    private val panelW: Int get() = (screenW * 0.94f).toInt()
    private val gap: Int get() = dp(8)
    private val tileW: Int get() = (panelW - 2 * dp(14) - MAX_FAVS * gap) / MAX_FAVS
    private val tileH: Int get() = tileW * 66 / 100
    private val panelH: Int get() = tileH + 2 * dp(14)
    private val dockHomeTop: Int get() = screenH - dp(46) - panelH
    private val dockAllTop: Int get() = dp(64)
    private val gridTopAll: Int get() = dockAllTop + panelH + dp(22)
    private val peekShift: Float get() = (dockHomeTop + panelH + dp(8) - gridTopAll).toFloat()

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        if (!prefs.contains("icon_style")) prefs.edit().putString("icon_style", "tvos").apply()
        if (!prefs.getBoolean("island_off_v2", false)) {
            prefs.edit().putBoolean("island_on", false).putBoolean("island_off_v2", true).apply()
        }
        buildUi()
        applyWallpaper()
        maybeAutoStart()
        if (!prefs.getBoolean("setup_done", false)) startActivity(Intent(this, SetupActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        if (::videoWallpaperView.isInitialized && !prefs.getString("video_wallpaper_uri", null).isNullOrBlank()) {
            videoWallpaperView.post {
                if (videoWallpaperView.visibility == View.VISIBLE && !videoWallpaperView.isPlaying) {
                    try { videoWallpaperView.start() } catch (_: Exception) { }
                }
            }
        }
        resumed = true
        refresh(false)
        if (prefs.getBoolean("style_dirty", false)) {
            prefs.edit().putBoolean("style_dirty", false).apply()
            applyGlass()
            refreshIcons()
        }
        bar.refreshProfile()
        bar.refreshWeather(false)
        resetIdle()
    }

    override fun onPause() {
        if (::videoWallpaperView.isInitialized && videoWallpaperView.isPlaying) {
            videoWallpaperView.pause()
        }
        super.onPause()
        resumed = false
        handler.removeCallbacks(idleRunnable)
        if (saverShowing) {
            saverShowing = false
            handler.removeCallbacks(saverRunnable)
            saverLayer.visibility = View.GONE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!saverShowing &&
            settingsLayer.visibility != View.VISIBLE &&
            ev.x >= screenW * 0.72f &&
            ev.y <= screenH * 0.18f
        ) {
            if (ev.action == MotionEvent.ACTION_UP) {
                ControlCenterDialog.show(
                    this,
                    onOpenLauncherSettings = { openSettings() },
                    onTriggerStandby = { showScreensaver() },
                    backgroundBlur = blurredWallpaper
                )
            }
            return true
        }
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (settingsLayer.visibility == View.VISIBLE) popPage()
        else if (allMode) exitAll()
    }

    // ---------------------------------------------------------------- UI building

    private fun roundOutline(r: Int): ViewOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, r.toFloat())
        }
    }

    private fun cardBg(): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(62, 62, 72), Color.rgb(24, 24, 30))
        )
        g.cornerRadius = dp(16).toFloat()
        return g
    }

    private fun ringDrawable(moving: Boolean): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dp(16).toFloat()
        if (moving || prefs.getBoolean("focus_outline", true)) {
            g.setStroke(dp(prefs.getInt("outline_dp", 3)), if (moving) Color.rgb(255, 214, 10) else Color.WHITE)
        }
        return g
    }

    private fun buildUi() {
        root = FrameLayout(this)
        root.clipChildren = false
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(27, 27, 58), Color.rgb(10, 10, 18))
        )

        wallpaperView = ImageView(this)
        wallpaperView.scaleType = ImageView.ScaleType.CENTER_CROP
        root.addView(wallpaperView, FrameLayout.LayoutParams(-1, -1))

        // Video wallpaper sits above the still image and below all launcher UI.
        videoWallpaperView = VideoView(this)
        videoWallpaperView.visibility = View.GONE
        root.addView(videoWallpaperView, FrameLayout.LayoutParams(-1, -1))

        val dim = View(this)
        dim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(50, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(110, 0, 0, 0))
        )
        root.addView(dim, FrameLayout.LayoutParams(-1, -1))

        // blurred dark background that fades in with All apps
        allBg = ImageView(this)
        allBg.scaleType = ImageView.ScaleType.CENTER_CROP
        allBg.setBackgroundColor(Color.argb(110, 8, 8, 14))
        allBg.setColorFilter(Color.argb(90, 0, 0, 0))
        allBg.alpha = 0f
        root.addView(allBg, FrameLayout.LayoutParams(-1, -1))

        // All apps grid (sits under the dock, peeks out at the bottom on the home screen)
        allAppsRecycler = RecyclerView(this)
        allAppsRecycler.layoutManager = GridLayoutManager(this, MAX_FAVS)
        allAppsRecycler.clipToPadding = false
        allAppsRecycler.clipChildren = false
        allAppsRecycler.setPadding(dp(14), dp(14), dp(14), dp(60))
        allAppsRecycler.adapter = gridAdapter
        allAppsRecycler.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        allAppsRecycler.alpha = 0.55f
        allAppsRecycler.translationY = peekShift
        val glp = FrameLayout.LayoutParams(panelW, -1, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        glp.topMargin = gridTopAll
        root.addView(allAppsRecycler, glp)

        // weather pill (left) and date/time pill with avatar (right)
        bar = TopBar.install(this, root, prefs, screenW, screenH) { openSettings() }

        // glass dock with the 6 favourites
        dockHolder = FrameLayout(this)
        dockHolder.clipChildren = false
        val glassClip = FrameLayout(this)
        glassClip.clipToOutline = true
        glassClip.outlineProvider = roundOutline(dp(34))
        blurView = ImageView(this)
        blurView.scaleType = ImageView.ScaleType.CENTER_CROP
        glassClip.addView(blurView, FrameLayout.LayoutParams(screenW, screenH))
        glassTint = View(this)
        glassClip.addView(glassTint, FrameLayout.LayoutParams(-1, -1))
        dockHolder.addView(glassClip, FrameLayout.LayoutParams(-1, -1))

        homeRow = LinearLayout(this)
        homeRow.orientation = LinearLayout.HORIZONTAL
        homeRow.gravity = Gravity.CENTER
        homeRow.clipChildren = false
        dockHolder.addView(homeRow, FrameLayout.LayoutParams(-1, -1))

        caretView = ChevronView(this)
        caretView.alpha = 0f
        caretView.translationY = -dp(28).toFloat()
        dockHolder.addView(caretView, FrameLayout.LayoutParams(dp(30), dp(15), Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        // keep the blurred wallpaper aligned with the real wallpaper, also while the dock moves
        dockHolder.viewTreeObserver.addOnPreDrawListener {
            val a = IntArray(2)
            val b = IntArray(2)
            dockHolder.getLocationInWindow(a)
            root.getLocationInWindow(b)
            val tx = -(a[0] - b[0]).toFloat()
            val ty = -(a[1] - b[1]).toFloat()
            if (blurView.translationX != tx) blurView.translationX = tx
            if (blurView.translationY != ty) blurView.translationY = ty
            true
        }

        val dlp = FrameLayout.LayoutParams(panelW, panelH, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        dlp.topMargin = dockHomeTop
        root.addView(dockHolder, dlp)
        applyGlass()

        // settings screen
        settingsLayer = FrameLayout(this)
        settingsLayer.visibility = View.GONE
        settingsLayer.isClickable = true
        settingsLayer.setBackgroundColor(Color.argb(247, 10, 12, 20))
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.gravity = Gravity.CENTER
        val bigIcon = ImageView(this)
        bigIcon.setImageResource(android.R.drawable.ic_menu_preferences)
        bigIcon.setColorFilter(Color.WHITE)
        bigIcon.setPadding(dp(30), dp(30), dp(30), dp(30))
        val ibg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(110, 110, 120), Color.rgb(60, 60, 70))
        )
        ibg.cornerRadius = dp(34).toFloat()
        bigIcon.background = ibg
        left.addView(bigIcon, LinearLayout.LayoutParams(dp(150), dp(150)))
        settingsTitle = TextView(this)
        settingsTitle.textSize = 34f
        settingsTitle.setTextColor(Color.WHITE)
        settingsTitle.typeface = Typeface.DEFAULT_BOLD
        settingsTitle.gravity = Gravity.CENTER
        val stlp = LinearLayout.LayoutParams(-2, -2)
        stlp.topMargin = dp(18)
        left.addView(settingsTitle, stlp)
        val subtitle = TextView(this)
        subtitle.text = "Pixel TV"
        subtitle.textSize = 16f
        subtitle.setTextColor(Color.argb(150, 255, 255, 255))
        left.addView(subtitle, LinearLayout.LayoutParams(-2, -2))
        settingsLayer.addView(left, FrameLayout.LayoutParams((screenW * 0.33f).toInt(), -1))

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        settingsHeader = FrameLayout(this)
        right.addView(settingsHeader, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this)
        settingsList = LinearLayout(this)
        settingsList.orientation = LinearLayout.VERTICAL
        scroll.addView(settingsList, LinearLayout.LayoutParams(-1, -2))
        right.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val rlp = FrameLayout.LayoutParams((screenW * 0.60f).toInt(), -1, Gravity.END)
        rlp.setMargins(0, dp(36), dp(50), dp(36))
        settingsLayer.addView(right, rlp)
        root.addView(settingsLayer, FrameLayout.LayoutParams(-1, -1))

        // screensaver / StandBy overlay
        saverLayer = FrameLayout(this)
        saverLayer.visibility = View.GONE
        saverLayer.isClickable = true
        saverLayer.setBackgroundColor(Color.BLACK)
        saverImage = ImageView(this)
        saverImage.scaleType = ImageView.ScaleType.CENTER_CROP
        saverLayer.addView(saverImage, FrameLayout.LayoutParams(-1, -1))
        saverClockHost = FrameLayout(this)
        saverLayer.addView(saverClockHost, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(saverLayer, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)
    }

    private fun applyGlass() {
        val mode = prefs.getInt("glass", 0)
        val g = GradientDrawable()
        g.cornerRadius = dp(34).toFloat()
        when (mode) {
            0 -> g.setColor(Color.argb(105, 18, 20, 28))
            1 -> g.setColor(Color.argb(80, 255, 255, 255))
            else -> g.setColor(Color.argb(26, 255, 255, 255))
        }
        g.setStroke(dp(1), Color.argb(100, 255, 255, 255))
        glassTint.background = g
        bar.setGlass(mode)
    }

    // ---------------------------------------------------------------- All apps open / close

    private fun enterAll() {
        if (allMode) return
        allMode = true
        val dur = 330L
        val ip = DecelerateInterpolator()
        dockHolder.animate().translationY((dockAllTop - dockHomeTop).toFloat()).setDuration(dur).setInterpolator(ip).start()
        allAppsRecycler.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        allAppsRecycler.animate().translationY(0f).alpha(1f).setDuration(dur).setInterpolator(ip).start()
        allBg.animate().alpha(1f).setDuration(dur).start()
        bar.container.animate().alpha(0f).setDuration(200).start()
        bar.setFocusable(false)
        caretView.animate().alpha(1f).setDuration(dur).start()
        allAppsRecycler.scrollToPosition(0)
        allAppsRecycler.post { allAppsRecycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    private fun exitAll() {
        if (!allMode) return
        allMode = false
        movingPkg = null
        val dur = 300L
        val ip = DecelerateInterpolator()
        dockHolder.animate().translationY(0f).setDuration(dur).setInterpolator(ip).start()
        allAppsRecycler.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        allAppsRecycler.animate().translationY(peekShift).alpha(0.55f).setDuration(dur).setInterpolator(ip).start()
        allBg.animate().alpha(0f).setDuration(dur).start()
        bar.container.animate().alpha(1f).setDuration(dur).start()
        bar.setFocusable(true)
        caretView.animate().alpha(0f).setDuration(200).start()
        homeRow.getChildAt(0)?.requestFocus()
    }

    private fun startMove(item: AppItem) {
        movingPkg = item.pkg
        (currentFocus as? FrameLayout)?.foreground = ringDrawable(true)
        toast("Use the arrow keys to move, OK to drop")
    }

    private fun endMove() {
        movingPkg = null
        (currentFocus as? FrameLayout)?.foreground = ringDrawable(false)
    }

    private fun handleMoveKey(code: Int) {
        val pkg = movingPkg ?: return
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK) {
            endMove()
            return
        }
        var delta = 0
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) delta = -1
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT) delta = 1
        if (code == KeyEvent.KEYCODE_DPAD_UP) delta = -MAX_FAVS
        if (code == KeyEvent.KEYCODE_DPAD_DOWN) delta = MAX_FAVS
        if (delta == 0) return
        val items = gridAdapter.items.toMutableList()
        val i = items.indexOfFirst { it.pkg == pkg }
        if (i < 0) {
            movingPkg = null
            return
        }
        val j = i + delta
        if (j < 0 || j >= items.size) return
        val moved = items.removeAt(i)
        items.add(j, moved)
        gridAdapter.items = items
        gridAdapter.notifyItemMoved(i, j)
        prefs.edit().putString("order", items.joinToString(",") { it.pkg }).apply()
        allAppsRecycler.scrollToPosition(j)
        allAppsRecycler.post { allAppsRecycler.findViewHolderForAdapterPosition(j)?.itemView?.requestFocus() }
    }

    // ---------------------------------------------------------------- tiles

    private fun makeTile(withCaption: Boolean): Tile {
        val v = FrameLayout(this)
        v.isFocusable = true
        v.isClickable = true
        v.isLongClickable = true
        v.background = cardBg()
        v.clipToOutline = true
        v.outlineProvider = roundOutline(dp(16))
        val iv = ImageView(this)
        v.addView(iv, FrameLayout.LayoutParams(-1, -1))
        val shine = View(this)
        shine.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(55, 255, 255, 255), Color.argb(0, 255, 255, 255))
        )
        v.addView(shine, FrameLayout.LayoutParams(-1, tileH / 2))

        val cap: TextView? = if (withCaption) TextView(this) else null
        var cell: View = v
        if (cap != null) {
            val c = FrameLayout(this)
            c.clipChildren = false
            c.addView(v, FrameLayout.LayoutParams(tileW, tileH))
            cap.textSize = 15f
            cap.setTextColor(Color.WHITE)
            cap.gravity = Gravity.CENTER
            cap.setSingleLine()
            cap.ellipsize = android.text.TextUtils.TruncateAt.END
            cap.alpha = 0f
            val cl = FrameLayout.LayoutParams(tileW, -2)
            cl.topMargin = tileH + dp(10)
            c.addView(cap, cl)
            cell = c
        }

        v.setOnFocusChangeListener { view, has ->
            view.animate()
                .scaleX(if (has) 1.12f else 1f)
                .scaleY(if (has) 1.12f else 1f)
                .translationZ(if (has) dp(10).toFloat() else 0f)
                .setDuration(130)
                .start()
            val tagged = (view.tag as? AppItem)?.pkg
            val mv = movingPkg != null && movingPkg == tagged
            v.foreground = if (has) ringDrawable(mv) else null
            cap?.animate()?.alpha(if (has) 1f else 0f)?.setDuration(120)?.start()
            if (has && cap == null && !allMode) (view.tag as? AppItem)?.let { Island.show(this, it, nameOf(it)) }
        }
        v.setOnClickListener { view ->
            (view.tag as? AppItem)?.let { launchPackage(it.pkg) }
        }
        v.setOnLongClickListener { view ->
            (view.tag as? AppItem)?.let { showOptions(it) }
            true
        }
        return Tile(v, iv, cell, cap)
    }

    private fun bindTile(t: Tile, item: AppItem) {
        if (item.pkg.startsWith("folder:")) {
            FolderUi.bind(this, t, item)
            return
        }
        t.caption?.text = nameOf(item)
        TileArt.apply(
            this, t.root, t.iv, item.pkg, item.banner, item.icon, customIcon(item.pkg),
            tileH, prefs.getString("icon_style", "tvos") ?: "tvos", dp(16)
        )
    }

    inner class GridAdapter : RecyclerView.Adapter<VH>() {
        var items: List<AppItem> = emptyList()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val t = makeTile(true)
            val lp = RecyclerView.LayoutParams(tileW, tileH + dp(44))
            lp.setMargins(gap / 2, dp(4), gap / 2, dp(8))
            t.cell.layoutParams = lp
            return VH(t)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val item = items[position]
            h.tile.root.tag = item
            bindTile(h.tile, item)
        }

        override fun getItemCount() = items.size
    }

    // ---------------------------------------------------------------- apps and favourites

    private fun nameOf(item: AppItem): String =
        prefs.getString("name_${item.pkg}", null)?.takeIf { it.isNotBlank() } ?: item.label

    private fun labelFor(pkg: String): String =
        allItems.firstOrNull { it.pkg == pkg }?.let { nameOf(it) } ?: pkg

    private fun queryApps(): List<AppItem> {
        val pm = packageManager
        val hidden: Set<String> = prefs.getStringSet("hidden", emptySet()) ?: emptySet()
        val seen = LinkedHashMap<String, AppItem>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val q = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(q, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == packageName || pkg in hidden || seen.containsKey(pkg)) continue
                val banner: Drawable? = try { ri.activityInfo.loadBanner(pm) } catch (e: Exception) { null }
                seen[pkg] = AppItem(pkg, ri.loadLabel(pm).toString(), banner, ri.loadIcon(pm))
            }
        }
        val order = (prefs.getString("order", "") ?: "").split(",").filter { it.isNotEmpty() }
        return seen.values.sortedWith(
            compareBy<AppItem>({ val i = order.indexOf(it.pkg); if (i < 0) Int.MAX_VALUE else i }, { nameOf(it).lowercase() })
        )
    }

    private fun refresh(force: Boolean) {
        val list = queryApps()
        val sig = list.joinToString(",") { it.pkg }
        if (!force && sig == lastSig) return
        lastSig = sig
        allItems = list
        if (prefs.getString("favs", null) == null && list.isNotEmpty()) {
            prefs.edit().putString("favs", list.take(MAX_FAVS).joinToString(",") { it.pkg }).apply()
        }
        gridAdapter.items = Folders.compose(this, list)
        gridAdapter.notifyDataSetChanged()
        rebuildHome(null)
        if (allMode) {
            allAppsRecycler.post { allAppsRecycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
        }
    }

    private fun currentFavs(): List<AppItem> {
        val saved = prefs.getString("favs", null) ?: return emptyList()
        return saved.split(",").filter { it.isNotEmpty() }
            .mapNotNull { p -> allItems.firstOrNull { it.pkg == p } }
            .take(MAX_FAVS)
    }

    private fun favPkgs(): List<String> = currentFavs().map { it.pkg }

    private fun setFavs(list: List<String>, focusPkg: String?) {
        prefs.edit().putString("favs", list.joinToString(",")).apply()
        rebuildHome(focusPkg)
    }

    private fun rebuildHome(focusPkg: String?) {
        homeRow.removeAllViews()
        for (item in currentFavs()) {
            val t = makeTile(false)
            t.root.tag = item
            bindTile(t, item)
            val lp = LinearLayout.LayoutParams(tileW, tileH)
            lp.setMargins(gap / 2, 0, gap / 2, 0)
            homeRow.addView(t.cell, lp)
        }
        if (!allMode && settingsLayer.visibility != View.VISIBLE) {
            homeRow.post {
                var target: View? = homeRow.getChildAt(0)
                if (focusPkg != null) {
                    for (i in 0 until homeRow.childCount) {
                        if ((homeRow.getChildAt(i).tag as? AppItem)?.pkg == focusPkg) target = homeRow.getChildAt(i)
                    }
                }
                target?.requestFocus()
            }
        }
    }

    private fun addFavourite(item: AppItem) {
        val favs = favPkgs().toMutableList()
        if (item.pkg in favs) {
            toast("Already in Favourites")
            return
        }
        if (favs.size < MAX_FAVS) {
            favs.add(item.pkg)
            setFavs(favs, null)
            toast("Added to Favourites")
            return
        }
        val m = ArrayList<MenuItem>()
        for (i in favs.indices) {
            m.add(MenuItem(labelFor(favs[i])) {
                favs[i] = item.pkg
                setFavs(favs, null)
            })
        }
        showMenu("Dock is full. Replace which app?", m, currentFocus)
    }

    private fun moveFav(item: AppItem, delta: Int) {
        val favs = favPkgs().toMutableList()
        val i = favs.indexOf(item.pkg)
        val j = i + delta
        if (i < 0 || j < 0 || j >= favs.size) return
        val t = favs[i]
        favs[i] = favs[j]
        favs[j] = t
        setFavs(favs, item.pkg)
    }

    private fun launchPackage(pkg: String) {
        if (pkg.startsWith("folder:")) {
            FolderUi.open(this, pkg) { refresh(true) }
            return
        }
        val pm = packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (i == null) {
            toast("App not found")
            return
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        RecentLog.log(this, pkg)
        val src = currentFocus
        AppAnim.play(this, src, prefs) {
            if (allMode) exitAll()
            try { startActivity(i) } catch (e: Exception) { toast("Could not open the app") }
        }
    }

    private fun openAppInfo(pkg: String) {
        try {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) { toast("App info is not available on this device") }
    }

    private fun uninstall(pkg: String) {
        try {
            val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) { toast("Cannot uninstall this app") }
    }

    private fun openSystem(action: String) {
        try {
            val i = Intent(action)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) { toast("Not available on this device") }
    }

    private fun refreshIcons() {
        iconCache.evictAll()
        gridAdapter.notifyItemRangeChanged(0, gridAdapter.itemCount)
        rebuildHome(null)
    }

    // ---------------------------------------------------------------- remote keys

    private fun handleKey(code: Int): Boolean {
        if (Remap.handle(this, code)) return true
        if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (!allMode && !bar.owns(currentFocus)) {
                enterAll()
                return true
            }
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            ControlCenterDialog.show(
                this,
                onOpenLauncherSettings = { openSettings() },
                onTriggerStandby = { showScreensaver() },
                backgroundBlur = blurredWallpaper
            )
            return true
        }
        return false
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN) {
            cancelAutoStart()
            resetIdle()
        }
        if (saverShowing) {
            if (e.action == KeyEvent.ACTION_DOWN) hideScreensaver()
            return true
        }
        if (movingPkg != null) {
            if (e.action == KeyEvent.ACTION_DOWN) handleMoveKey(e.keyCode)
            return true
        }
        if (e.keyCode == KeyEvent.KEYCODE_BACK) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                if (settingsLayer.visibility == View.VISIBLE) popPage()
                else if (allMode) exitAll()
            }
            return true
        }
        if (settingsLayer.visibility == View.VISIBLE) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && handleKey(e.keyCode)) return true
        return super.dispatchKeyEvent(e)
    }

    // ---------------------------------------------------------------- auto start

    private fun bootCount(): Int = try {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (e: Exception) { -1 }

    private fun maybeAutoStart() {
        prefs.getString("autostart", null) ?: return
        if (firedThisProcess) return
        firedThisProcess = true
        val boot = bootCount()
        val isBoot = if (boot >= 0) boot != prefs.getInt("last_boot", -2)
        else SystemClock.elapsedRealtime() < 120_000
        if (boot >= 0) prefs.edit().putInt("last_boot", boot).apply()
        if (!isBoot) return
        handler.postDelayed(autoRunnable, 1000)
    }

    private fun cancelAutoStart() = handler.removeCallbacks(autoRunnable)

    // called by other windows (folder popup) so the idle timer does not fire while the user is active
    fun userActive() {
        cancelAutoStart()
        resetIdle()
    }

    // ---------------------------------------------------------------- StandBy / screensaver

    private fun idleMinutes(): Int =
        prefs.getInt("idle_min", 3).let { if (it > 0) it else prefs.getInt("idle_prev", 3) }

    private fun resetIdle() {
        handler.removeCallbacks(idleRunnable)
        val m = prefs.getInt("idle_min", 3)
        if (m > 0 && resumed && !saverShowing) handler.postDelayed(idleRunnable, m * 60_000L)
    }

    private fun accentColor(): Int =
        colorValues[prefs.getInt("clock_color", 1).coerceIn(0, colorValues.size - 1)]

    private fun clockTypeface(): Typeface = when (prefs.getInt("clock_font", 1)) {
        0 -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
        1 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        2 -> Typeface.create("sans-serif", Typeface.NORMAL)
        3 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
        4 -> Typeface.create("sans-serif", Typeface.BOLD)
        5 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
        6 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        7 -> Typeface.SERIF
        8 -> Typeface.MONOSPACE
        9 -> Typeface.create("casual", Typeface.NORMAL)
        10 -> Typeface.create("cursive", Typeface.NORMAL)
        else -> {
            val dir = getExternalFilesDir(null)
            val f = if (dir != null) File(dir, "clock_font.ttf") else null
            try {
                if (f != null && f.exists()) Typeface.createFromFile(f) else Typeface.DEFAULT
            } catch (e: Exception) { Typeface.DEFAULT }
        }
    }

    private fun posGravity(i: Int): Int = when (i) {
        0 -> Gravity.CENTER
        1 -> Gravity.BOTTOM or Gravity.START
        2 -> Gravity.BOTTOM or Gravity.END
        3 -> Gravity.TOP or Gravity.START
        else -> Gravity.TOP or Gravity.END
    }

    private fun buildClockView(style: Int, scale: Float): View {
        val tf = clockTypeface()
        val accent = accentColor()
        return when (style) {
            1 -> {
                val c = TextClock(this)
                c.format12Hour = "hmm"
                c.format24Hour = "HHmm"
                c.textSize = 150f * scale
                c.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
                c.setTextColor(accent)
                c.letterSpacing = -0.04f
                c
            }
            2 -> {
                val a = WidgetClockView(this)
                a.accent = accent
                val size = (300 * scale * resources.displayMetrics.density).toInt()
                a.layoutParams = FrameLayout.LayoutParams(size, size)
                a
            }
            3 -> {
                val box = LinearLayout(this)
                box.orientation = LinearLayout.VERTICAL
                val label = TextClock(this)
                label.format12Hour = "EEE MMM"
                label.format24Hour = "EEE MMM"
                label.textSize = 38f * scale
                label.setTextColor(accent)
                label.typeface = Typeface.DEFAULT_BOLD
                val num = TextClock(this)
                num.format12Hour = "d"
                num.format24Hour = "d"
                num.textSize = 160f * scale
                num.setTextColor(Color.WHITE)
                num.typeface = tf
                box.addView(label, LinearLayout.LayoutParams(-2, -2))
                box.addView(num, LinearLayout.LayoutParams(-2, -2))
                box
            }
            4 -> TwoWidgets.build(this, scale, accent)
            else -> {
                val c = TextClock(this)
                c.format12Hour = "h:mm"
                c.format24Hour = "HH:mm"
                c.textSize = 140f * scale
                c.typeface = tf
                c.setTextColor(Color.argb(230, 255, 255, 255))
                c.setShadowLayer(24f * scale, 0f, 4f, Color.argb(90, 0, 0, 0))
                c
            }
        }
    }

    private fun applySaverClockStyle() {
        saverClockHost.removeAllViews()
        // on small screens (phones) shrink the clock so it fits
        val fit = minOf(1f, screenH / dp(440).toFloat())
        val v = buildClockView(prefs.getInt("clock_style", DEFAULT_STYLE), fit)
        saverClockHost.addView(v, v.layoutParams ?: FrameLayout.LayoutParams(-2, -2))
        val lp = saverClockHost.layoutParams as FrameLayout.LayoutParams
        lp.gravity = posGravity(prefs.getInt("clock_pos", 0))
        lp.setMargins(dp(64), dp(48), dp(64), dp(48))
        saverClockHost.layoutParams = lp
    }

    private fun saverFiles(): List<File> {
        val out = ArrayList<File>()
        File(filesDir, "saver").listFiles()?.sortedBy { it.name }?.let { out.addAll(it) }
        getExternalFilesDir("screensaver")?.listFiles()
            ?.filter { f -> f.name.lowercase().let { n -> n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") } }
            ?.sortedBy { it.name }
            ?.let { out.addAll(it) }
        if (out.isEmpty()) wallpaperFile()?.let { out.add(it) }
        return out
    }

    private fun nextSaverImage(first: Boolean) {
        val files = saverFiles()
        if (files.isEmpty()) {
            saverImage.setImageDrawable(null)
            return
        }
        if (!first && files.size <= 1) return
        val f = files[saverIndex % files.size]
        saverIndex++
        Thread {
            val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { FileInputStream(f) }
            handler.post {
                if (saverShowing && bmp != null) {
                    if (first) {
                        saverImage.alpha = 1f
                        saverImage.setImageBitmap(bmp)
                    } else {
                        saverImage.animate().alpha(0f).setDuration(500).withEndAction {
                            saverImage.setImageBitmap(bmp)
                            saverImage.animate().alpha(1f).setDuration(700).start()
                        }.start()
                    }
                }
            }
        }.start()
    }

    private fun showScreensaver() {
        if (saverShowing) return
        if (dialogs > 0 || settingsLayer.visibility == View.VISIBLE) {
            resetIdle()
            return
        }
        saverShowing = true
        applySaverClockStyle()
        saverImage.setImageDrawable(null)
        saverLayer.alpha = 0f
        saverLayer.visibility = View.VISIBLE
        saverLayer.animate().alpha(1f).setDuration(500).start()
        saverIndex = 0
        nextSaverImage(true)
        handler.postDelayed(saverRunnable, 20_000)
    }

    private fun hideScreensaver() {
        saverShowing = false
        handler.removeCallbacks(saverRunnable)
        saverLayer.animate().cancel()
        saverLayer.visibility = View.GONE
        resetIdle()
    }

    // ---------------------------------------------------------------- compact glass popup menu

    fun showMenu(title: String, items: List<MenuItem>, anchor: View? = null) {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val menuW = (screenW * 0.19f).toInt().coerceIn(dp(210), dp(300))
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.cornerRadius = dp(20).toFloat()
        bg.setColor(Color.argb(238, 30, 32, 40))
        bg.setStroke(dp(1), Color.argb(80, 255, 255, 255))
        card.background = bg
        card.setPadding(dp(8), dp(10), dp(8), dp(8))
        val t = TextView(this)
        t.text = title
        t.textSize = 12f
        t.setTextColor(Color.argb(170, 255, 255, 255))
        t.setSingleLine()
        t.setPadding(dp(10), 0, dp(10), dp(6))
        card.addView(t, LinearLayout.LayoutParams(-1, -2))
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        var first: View? = null
        for (mi in items) {
            val row = TextView(this)
            row.text = mi.text
            row.textSize = 14f
            row.setSingleLine()
            val normal = if (mi.danger) Color.rgb(255, 105, 97) else Color.WHITE
            row.setTextColor(normal)
            row.setPadding(dp(10), dp(8), dp(10), dp(8))
            row.isFocusable = true
            row.isClickable = true
            row.setOnFocusChangeListener { v, has ->
                val tv = v as TextView
                if (has) {
                    val pill = GradientDrawable()
                    pill.cornerRadius = dp(10).toFloat()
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
            lp.bottomMargin = dp(2)
            list.addView(row, lp)
            if (first == null) first = row
        }
        val sv = ScrollView(this)
        sv.addView(list)
        card.addView(sv, LinearLayout.LayoutParams(-1, -2))
        d.setContentView(card)
        val w = d.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(menuW, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (anchor != null) {
                val loc = IntArray(2)
                anchor.getLocationOnScreen(loc)
                val estH = items.size * dp(34) + dp(44)
                val wl = w.attributes
                wl.gravity = Gravity.TOP or Gravity.START
                wl.x = (loc[0] + anchor.width / 2 - menuW / 2).coerceIn(dp(12), maxOf(dp(12), screenW - menuW - dp(12)))
                wl.y = (loc[1] - dp(8)).coerceIn(dp(12), maxOf(dp(12), screenH - estH - dp(12)))
                w.attributes = wl
            }
        }
        dialogs++
        d.setOnDismissListener {
            dialogs--
            resetIdle()
        }
        d.show()
        first?.requestFocus()
    }

    private fun show(b: AlertDialog.Builder) {
        val d = b.create()
        dialogs++
        d.setOnDismissListener {
            dialogs--
            resetIdle()
        }
        d.show()
    }

    private fun pickAppMenu(title: String, onPick: (String?) -> Unit) {
        val items = ArrayList<MenuItem>()
        items.add(MenuItem("None") { onPick(null) })
        for (a in allItems) items.add(MenuItem(nameOf(a)) { onPick(a.pkg) })
        showMenu(title, items)
    }

    private fun showOptions(item: AppItem) {
        val focused = currentFocus
        if (item.pkg.startsWith("folder:")) {
            showMenu(nameOf(item), FolderUi.folderMenu(this, item, { startMove(item) }, { refresh(true) }), focused)
            return
        }
        val inFav = item.pkg in favPkgs()
        val isGridTile = allMode && (focused?.tag as? AppItem)?.pkg == item.pkg &&
            (focused.parent as? View)?.let { it !== homeRow } == true
        val m = ArrayList<MenuItem>()
        m.add(MenuItem("Open") { launchPackage(item.pkg) })
        if (isGridTile) m.add(MenuItem("Move tile") { startMove(item) })
        if (inFav) {
            m.add(MenuItem("Remove from Favourites") { setFavs(favPkgs().filter { it != item.pkg }, null) })
        } else {
            m.add(MenuItem("Add to Favourites") { addFavourite(item) })
        }
        FolderUi.addAppItems(this, item, m) { refresh(true) }
        m.add(MenuItem("Choose custom icon") { pickImage(REQ_ICON, item.pkg) })
        m.add(MenuItem("App Info") { openAppInfo(item.pkg) })
        m.add(MenuItem("More\u2026") { showMore(item, inFav, focused) })
        m.add(MenuItem("Uninstall", true) { uninstall(item.pkg) })
        showMenu(nameOf(item), m, focused)
    }

    private fun showMore(item: AppItem, inFav: Boolean, anchor: View?) {
        val isAuto = prefs.getString("autostart", null) == item.pkg
        val m = ArrayList<MenuItem>()
        m.add(MenuItem("Rename") { showRename(item) })
        m.add(MenuItem("Reset icon and name") {
            File(filesDir, "icons/${item.pkg}.png").delete()
            prefs.edit().remove("name_${item.pkg}").apply()
            refresh(true)
            refreshIcons()
        })
        if (inFav) {
            m.add(MenuItem("Move left in dock") { moveFav(item, -1) })
            m.add(MenuItem("Move right in dock") { moveFav(item, 1) })
        }
        m.add(MenuItem(if (isAuto) "Remove auto-start" else "Set as auto-start app") {
            if (isAuto) {
                prefs.edit().remove("autostart").apply()
            } else {
                prefs.edit().putString("autostart", item.pkg).putInt("last_boot", bootCount()).apply()
            }
            toast(if (isAuto) "Auto-start removed" else "${nameOf(item)} will open at boot")
        })
        m.add(MenuItem("Hide app") {
            val set = HashSet(prefs.getStringSet("hidden", emptySet()) ?: emptySet())
            set.add(item.pkg)
            prefs.edit().putStringSet("hidden", set).apply()
            refresh(true)
        })
        showMenu(nameOf(item), m, anchor)
    }

    private fun showRename(item: AppItem) {
        val et = EditText(this)
        et.setText(nameOf(item))
        et.setSelectAllOnFocus(true)
        et.setSingleLine()
        show(AlertDialog.Builder(this).setTitle("Rename app").setView(et)
            .setPositiveButton("Save") { _, _ ->
                val n = et.text.toString().trim()
                val e = prefs.edit()
                if (n.isEmpty() || n == item.label) e.remove("name_${item.pkg}") else e.putString("name_${item.pkg}", n)
                e.apply()
                refresh(true)
            }
            .setNegativeButton("Cancel", null))
    }

    // ---------------------------------------------------------------- settings screen

    private fun openSettings() {
        if (settingsLayer.visibility == View.VISIBLE) return
        pageStack.clear()
        pageStack.add(rootPage())
        settingsLayer.visibility = View.VISIBLE
        renderPage(0)
    }

    private fun closeSettings() {
        settingsLayer.visibility = View.GONE
        pageStack.clear()
        if (!allMode) homeRow.getChildAt(0)?.requestFocus()
        resetIdle()
    }

    private fun pushPage(p: SPage) {
        pageStack.add(p)
        renderPage(0)
    }

    private fun popPage() {
        if (pageStack.size <= 1) {
            closeSettings()
        } else {
            pageStack.removeAt(pageStack.size - 1)
            renderPage(0)
        }
    }

    private fun refreshSettings() {
        if (settingsLayer.visibility == View.VISIBLE && pageStack.isNotEmpty()) renderPage(settingsFocus)
    }

    private fun renderPage(focusIdx: Int) {
        val page = pageStack.last()
        settingsTitle.text = page.title
        settingsHeader.removeAllViews()
        val h = page.header
        if (h != null) settingsHeader.addView(h())
        settingsList.removeAllViews()
        val rows = page.rows()
        for (i in rows.indices) settingsList.addView(makeRow(rows[i], i))
        settingsList.post {
            val idx = focusIdx.coerceIn(0, maxOf(0, settingsList.childCount - 1))
            settingsList.getChildAt(idx)?.requestFocus()
        }
    }

    private fun makeSwitch(on: Boolean): View {
        val v = FrameLayout(this)
        val bg = GradientDrawable()
        bg.cornerRadius = dp(15).toFloat()
        bg.setColor(if (on) Color.rgb(52, 199, 89) else Color.argb(110, 120, 120, 128))
        v.background = bg
        val knob = View(this)
        val kb = GradientDrawable()
        kb.shape = GradientDrawable.OVAL
        kb.setColor(Color.WHITE)
        knob.background = kb
        val lp = FrameLayout.LayoutParams(dp(26), dp(26))
        lp.gravity = Gravity.CENTER_VERTICAL or (if (on) Gravity.END else Gravity.START)
        lp.setMargins(dp(2), 0, dp(2), 0)
        v.addView(knob, lp)
        return v
    }

    private fun makeRow(r: SRow, index: Int): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(10), dp(18), dp(10))
        row.isFocusable = true
        row.isClickable = true

        val ic = TextView(this)
        ic.text = r.icon ?: r.title.take(1)
        ic.textSize = 18f
        ic.setTextColor(Color.WHITE)
        ic.typeface = Typeface.DEFAULT_BOLD
        ic.gravity = Gravity.CENTER
        val ibg = GradientDrawable()
        ibg.cornerRadius = dp(10).toFloat()
        ibg.setColor(r.color)
        ic.background = ibg
        row.addView(ic, LinearLayout.LayoutParams(dp(38), dp(38)))

        val title = TextView(this)
        title.text = r.title
        title.textSize = 21f
        title.setTextColor(Color.WHITE)
        val tlp = LinearLayout.LayoutParams(0, -2, 1f)
        tlp.marginStart = dp(16)
        row.addView(title, tlp)

        val value = TextView(this)
        value.text = r.value()
        value.textSize = 18f
        value.setTextColor(Color.argb(150, 255, 255, 255))
        row.addView(value, LinearLayout.LayoutParams(-2, -2))

        var chevron: TextView? = null
        val tg = r.toggle
        if (tg != null) {
            val slp = LinearLayout.LayoutParams(dp(52), dp(30))
            slp.marginStart = dp(14)
            row.addView(makeSwitch(tg()), slp)
        } else {
            val ch = TextView(this)
            ch.text = ">"
            ch.textSize = 20f
            ch.setTextColor(Color.argb(150, 255, 255, 255))
            val clp = LinearLayout.LayoutParams(-2, -2)
            clp.marginStart = dp(14)
            row.addView(ch, clp)
            chevron = ch
        }

        row.setOnFocusChangeListener { _, has ->
            if (has) {
                settingsFocus = index
                val pill = GradientDrawable()
                pill.cornerRadius = dp(16).toFloat()
                pill.setColor(Color.argb(245, 255, 255, 255))
                row.background = pill
                title.setTextColor(Color.rgb(20, 20, 24))
                value.setTextColor(Color.argb(160, 20, 20, 24))
                chevron?.setTextColor(Color.argb(160, 20, 20, 24))
            } else {
                row.background = null
                title.setTextColor(Color.WHITE)
                value.setTextColor(Color.argb(150, 255, 255, 255))
                chevron?.setTextColor(Color.argb(150, 255, 255, 255))
            }
        }
        row.setOnClickListener { r.onClick() }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(6)
        row.layoutParams = lp
        return row
    }

    private fun makePreview(): View {
        val w = dp(380)
        val h = w * 9 / 16
        val card = FrameLayout(this)
        card.clipToOutline = true
        card.outlineProvider = roundOutline(dp(20))
        card.setBackgroundColor(Color.BLACK)
        val bg = ImageView(this)
        bg.scaleType = ImageView.ScaleType.CENTER_CROP
        bg.setImageBitmap(wallBmp)
        card.addView(bg, FrameLayout.LayoutParams(-1, -1))
        val host = FrameLayout(this)
        val v = buildClockView(prefs.getInt("clock_style", DEFAULT_STYLE), 0.3f)
        host.addView(v, v.layoutParams ?: FrameLayout.LayoutParams(-2, -2))
        val hlp = FrameLayout.LayoutParams(-2, -2, posGravity(prefs.getInt("clock_pos", 0)))
        hlp.setMargins(dp(14), dp(10), dp(14), dp(10))
        card.addView(host, hlp)
        val clp = FrameLayout.LayoutParams(w, h)
        clp.bottomMargin = dp(14)
        card.layoutParams = clp
        return card
    }

    private fun showProfileMenu() {
        val m = ArrayList<MenuItem>()
        m.add(MenuItem("Change name") {
            val et = EditText(this)
            et.setText(Profile.name(prefs))
            et.setSelectAllOnFocus(true)
            et.setSingleLine()
            show(AlertDialog.Builder(this).setTitle("Your Name").setView(et)
                .setPositiveButton("OK") { _, _ ->
                    val n = et.text.toString().trim()
                    if (n.isNotEmpty()) prefs.edit().putString("profile_name", n).apply()
                    bar.refreshProfile()
                    refreshSettings()
                }
                .setNegativeButton("Cancel", null))
        })
        m.add(MenuItem("Change avatar") {
            showMenu("Avatar", Profile.avatars.mapIndexed { i, e ->
                MenuItem(e) {
                    prefs.edit().putInt("profile_avatar", i).apply()
                    bar.refreshProfile()
                    refreshSettings()
                }
            })
        })
        showMenu("Profile", m)
    }

    private fun askWeatherCity() {
        val et = EditText(this)
        et.setText(prefs.getString("weather_city", "") ?: "")
        et.setSelectAllOnFocus(true)
        et.setSingleLine()
        show(AlertDialog.Builder(this).setTitle("Search City").setView(et)
            .setPositiveButton("Search") { _, _ ->
                val c = et.text.toString().trim()
                if (c.isNotEmpty()) {
                    prefs.edit().putString("weather_city", c).putString("weather_mode", "city").apply()
                    bar.refreshWeather(true)
                    refreshSettings()
                }
            }
            .setNegativeButton("Cancel", null))
    }

    private fun setWeatherMode(mode: String) {
        prefs.edit().putString("weather_mode", mode).apply()
        bar.refreshWeather(true)
        refreshSettings()
    }

    private fun setWeatherUnit(unit: String) {
        prefs.edit().putString("weather_unit", unit).apply()
        bar.refreshWeather(true)
        refreshSettings()
    }

    private fun rootPage() = SPage("Settings", rows = {
        listOf(
            SRow("Profile", Color.rgb(10, 132, 255),
                value = { Profile.name(prefs) },
                icon = Profile.avatar(prefs),
                onClick = { showProfileMenu() }),
            SRow("Control Centre", Color.rgb(90, 200, 250),
                onClick = {
                    closeSettings()
                    ControlCenterDialog.show(
                        this,
                        onOpenLauncherSettings = { openSettings() },
                        onTriggerStandby = { showScreensaver() },
                        backgroundBlur = blurredWallpaper
                    )
                }),
            SRow("Wi-Fi", Color.rgb(10, 132, 255),
                value = { NetInfo.wifi(this) },
                onClick = { openSystem(Settings.ACTION_WIFI_SETTINGS) }),
            SRow("Bluetooth", Color.rgb(10, 132, 255),
                value = { NetInfo.bluetooth(this) },
                onClick = { openSystem(Settings.ACTION_BLUETOOTH_SETTINGS) }),
            SRow("Home Screen", Color.rgb(88, 86, 214), onClick = { pushPage(homePage()) }),
            SRow("Recent Apps", Color.rgb(255, 159, 10), onClick = { pushPage(recentsPage()) }),
            SRow("Status Bar & Weather", Color.rgb(90, 200, 250), onClick = { pushPage(weatherPage()) }),
            SRow("StandBy Mode", Color.rgb(255, 159, 10),
                value = { if (prefs.getInt("idle_min", 3) > 0) "On" else "Off" },
                onClick = { pushPage(standbyPage()) }),
            SRow("Button Remap", Color.rgb(48, 176, 199), onClick = { startActivity(Intent(this, RemapActivity::class.java)) }),
            SRow("Auto-start App", Color.rgb(175, 82, 222),
                value = { prefs.getString("autostart", null)?.let { labelFor(it) } ?: "None" },
                onClick = {
                    pickAppMenu("Auto-start app") { pkg ->
                        val e = prefs.edit()
                        if (pkg == null) e.remove("autostart") else e.putString("autostart", pkg).putInt("last_boot", bootCount())
                        e.apply()
                        refreshSettings()
                    }
                }),
            SRow("Run Setup Again", Color.rgb(142, 142, 147), onClick = { startActivity(Intent(this, SetupActivity::class.java)) }),
            SRow("About", Color.rgb(142, 142, 147), value = { "Pixel TV 1.6" })
        )
    })

    private fun recentsPage() = SPage("Recent Apps", rows = {
        listOf(
            SRow("Open Recent Apps", Color.rgb(255, 159, 10),
                onClick = { startActivity(Intent(this, RecentsActivity::class.java)) }),
            SRow("Card Size", Color.rgb(10, 132, 255),
                value = { sizeNames[prefs.getInt("recents_card", 1).coerceIn(0, sizeNames.size - 1)] },
                onClick = {
                    showMenu("Card Size", sizeNames.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("recents_card", i).apply()
                            refreshSettings()
                        }
                    })
                }),
            SRow("RAM Usage", Color.rgb(52, 199, 89),
                toggle = { prefs.getBoolean("recents_ram", true) },
                onClick = {
                    prefs.edit().putBoolean("recents_ram", !prefs.getBoolean("recents_ram", true)).apply()
                    refreshSettings()
                })
        )
    })

    private fun weatherPage() = SPage("Status Bar & Weather", rows = {
        listOf(
            SRow("Weather Pill", Color.rgb(90, 200, 250),
                value = {
                    when (prefs.getString("weather_mode", "auto")) {
                        "off" -> "Off"
                        "city" -> "City"
                        else -> "My Location"
                    }
                },
                onClick = {
                    showMenu("Weather", listOf(
                        MenuItem("Use My Location") { setWeatherMode("auto") },
                        MenuItem("Choose City\u2026") { askWeatherCity() },
                        MenuItem("Don't Show Weather") { setWeatherMode("off") }
                    ))
                }),
            SRow("City", Color.rgb(48, 176, 199),
                value = { prefs.getString("weather_city", "") ?: "" },
                onClick = { askWeatherCity() }),
            SRow("Temperature Unit", Color.rgb(255, 159, 10),
                value = { if (prefs.getString("weather_unit", "c") == "f") "\u00B0F" else "\u00B0C" },
                onClick = {
                    showMenu("Unit", listOf(
                        MenuItem("Celsius") { setWeatherUnit("c") },
                        MenuItem("Fahrenheit") { setWeatherUnit("f") }
                    ))
                }),
            SRow("Refresh Now", Color.rgb(52, 199, 89),
                onClick = {
                    bar.refreshWeather(true)
                    toast("Updating weather\u2026")
                })
        )
    })

    private fun homePage() = SPage("Home Screen", rows = {
        listOf(
            SRow("Wallpaper", Color.rgb(255, 69, 58),
                value = {
                    when {
                        !prefs.getString("video_wallpaper_uri", null).isNullOrBlank() -> "Video"
                        wallpaperFile() != null -> "Custom image"
                        else -> "Default"
                    }
                },
                onClick = {
                    showMenu("Wallpaper", listOf(
                        MenuItem("Choose image") { pickImage(REQ_WALL, null) },
                        MenuItem("Choose video wallpaper") { pickVideoWallpaper() },
                        MenuItem("Remove wallpaper") {
                            File(filesDir, "wallpaper.jpg").delete()
                            prefs.edit().remove("video_wallpaper_uri").apply()
                            applyWallpaper()
                            refreshSettings()
                        }
                    ))
                }),
            SRow("Glass style", Color.rgb(90, 200, 250),
                value = { glassNames[prefs.getInt("glass", 0).coerceIn(0, glassNames.size - 1)] },
                onClick = {
                    showMenu("Glass style", glassNames.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("glass", i).apply()
                            applyGlass()
                            refreshSettings()
                        }
                    })
                }),
            SRow("Apps on Home", Color.rgb(52, 199, 89),
                value = { "${favPkgs().size} of $MAX_FAVS" },
                onClick = {
                    closeSettings()
                    enterAll()
                }),
            SRow("Hidden apps", Color.rgb(142, 142, 147),
                value = { (prefs.getStringSet("hidden", emptySet()) ?: emptySet()).size.toString() },
                onClick = {
                    prefs.edit().remove("hidden").apply()
                    refresh(true)
                    toast("Hidden apps restored")
                    refreshSettings()
                })
        ) + ExtraPages.homeRows(prefs, { t, m -> showMenu(t, m) }, { refreshSettings() }, { refreshIcons() })
    })

    private fun standbyPage() = SPage("StandBy Mode", header = { makePreview() }, rows = {
        listOf(
            SRow("StandBy", Color.rgb(52, 199, 89),
                toggle = { prefs.getInt("idle_min", 3) > 0 },
                onClick = {
                    val cur = prefs.getInt("idle_min", 3)
                    if (cur > 0) {
                        prefs.edit().putInt("idle_prev", cur).putInt("idle_min", 0).apply()
                    } else {
                        prefs.edit().putInt("idle_min", prefs.getInt("idle_prev", 3).let { if (it > 0) it else 3 }).apply()
                    }
                    resetIdle()
                    refreshSettings()
                }),
            SRow("Start after", Color.rgb(255, 159, 10),
                value = { "${idleMinutes()} min" },
                onClick = {
                    showMenu("Start after", idleLabels.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("idle_min", idleValues[i]).putInt("idle_prev", idleValues[i]).apply()
                            resetIdle()
                            refreshSettings()
                        }
                    })
                }),
            SRow("Style", Color.rgb(10, 132, 255),
                value = { styleNames[prefs.getInt("clock_style", DEFAULT_STYLE).coerceIn(0, styleNames.size - 1)] },
                onClick = {
                    showMenu("Style", styleNames.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("clock_style", i).apply()
                            refreshSettings()
                        }
                    })
                }),
            SRow("Clock font", Color.rgb(175, 82, 222),
                value = { fontNames[prefs.getInt("clock_font", 1).coerceIn(0, fontNames.size - 1)] },
                onClick = {
                    showMenu("Clock font", fontNames.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("clock_font", i).apply()
                            if (i == fontNames.size - 1) toast("Put your font as clock_font.ttf in the app's files folder")
                            refreshSettings()
                        }
                    })
                }),
            SRow("Clock color", Color.rgb(255, 69, 58),
                value = { colorNames[prefs.getInt("clock_color", 1).coerceIn(0, colorNames.size - 1)] },
                onClick = {
                    showMenu("Clock color", colorNames.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("clock_color", i).apply()
                            refreshSettings()
                        }
                    })
                }),
            SRow("Position", Color.rgb(48, 176, 199),
                value = { posNames[prefs.getInt("clock_pos", 0).coerceIn(0, posNames.size - 1)] },
                onClick = {
                    showMenu("Position", posNames.mapIndexed { i, n ->
                        MenuItem(n) {
                            prefs.edit().putInt("clock_pos", i).apply()
                            refreshSettings()
                        }
                    })
                }),
            SRow("Add images", Color.rgb(52, 199, 89),
                value = { (File(filesDir, "saver").listFiles()?.size ?: 0).toString() },
                onClick = { pickImage(REQ_SAVER, null) }),
            SRow("Remove my images", Color.rgb(142, 142, 147),
                onClick = {
                    File(filesDir, "saver").listFiles()?.forEach { it.delete() }
                    toast("StandBy images removed")
                    refreshSettings()
                }),
            SRow("Preview now", Color.rgb(255, 159, 10),
                onClick = {
                    closeSettings()
                    handler.postDelayed({ showScreensaver() }, 300)
                })
        )
    })

    // ---------------------------------------------------------------- images

    private fun pickVideoWallpaper() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            startActivityForResult(i, REQ_VIDEO_WALL)
        } catch (_: ActivityNotFoundException) {
            toast("No video picker is available on this TV")
        }
    }

    private fun pickImage(req: Int, pkg: String?) {
        pendingIconPkg = pkg
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            if (req == REQ_SAVER) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            startActivityForResult(i, req)
        } catch (e: ActivityNotFoundException) {
            val sub = when (req) {
                REQ_ICON -> "icons"
                REQ_SAVER -> "screensaver"
                else -> null
            }
            val dir = getExternalFilesDir(sub)?.absolutePath ?: "(storage not found)"
            val name = when (req) {
                REQ_ICON -> "$pkg.png"
                REQ_SAVER -> "any .jpg or .png"
                else -> "wallpaper.jpg"
            }
            toast("No file picker on this TV. Copy the image to: $dir/$name")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == REQ_VIDEO_WALL) {
            val videoUri = data.data ?: data.clipData?.getItemAt(0)?.uri
            if (videoUri == null) {
                toast("No video selected")
                return
            }
            try {
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                contentResolver.takePersistableUriPermission(videoUri, flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
                // Some document providers issue temporary rather than persistable grants.
            }
            prefs.edit().putString("video_wallpaper_uri", videoUri.toString()).apply()
            applyWallpaper()
            refreshSettings()
            return
        }
        val uris = ArrayList<Uri>()
        val cd = data.clipData
        if (cd != null) {
            for (i in 0 until cd.itemCount) uris.add(cd.getItemAt(i).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        if (uris.isEmpty()) return
        when (requestCode) {
            REQ_ICON -> {
                val pkg = pendingIconPkg ?: return
                val uri = uris[0]
                val bmp = decode(480, 270, Bitmap.Config.ARGB_8888) { contentResolver.openInputStream(uri) }
                if (bmp == null) {
                    toast("Could not open the image")
                    return
                }
                val dir = File(filesDir, "icons")
                dir.mkdirs()
                FileOutputStream(File(dir, "$pkg.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                refreshIcons()
            }
            REQ_WALL -> {
                prefs.edit().remove("video_wallpaper_uri").apply()
                val uri = uris[0]
                val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { contentResolver.openInputStream(uri) }
                if (bmp == null) {
                    toast("Could not open the image")
                    return
                }
                FileOutputStream(File(filesDir, "wallpaper.jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                applyWallpaper()
                refreshSettings()
            }
            REQ_SAVER -> {
                val dir = File(filesDir, "saver")
                dir.mkdirs()
                Thread {
                    var n = 0
                    for (u in uris) {
                        val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { contentResolver.openInputStream(u) }
                        if (bmp != null) {
                            val f = File(dir, "${System.currentTimeMillis()}_$n.jpg")
                            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                            n++
                        }
                    }
                    handler.post {
                        toast("Added $n image(s)")
                        refreshSettings()
                    }
                }.start()
            }
        }
    }

    private fun decode(maxW: Int, maxH: Int, cfg: Bitmap.Config, open: () -> InputStream?): Bitmap? {
        return try {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            open()?.use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null
            var s = 1
            while (o.outWidth / (s * 2) >= maxW && o.outHeight / (s * 2) >= maxH) s *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = s
            o2.inPreferredConfig = cfg
            open()?.use { BitmapFactory.decodeStream(it, null, o2) }
        } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
    }

    private fun customIcon(pkg: String): Bitmap? {
        iconCache.get(pkg)?.let { return it }
        val ext = getExternalFilesDir("icons")
        val file = listOfNotNull(
            File(filesDir, "icons/$pkg.png"),
            if (ext != null) File(ext, "$pkg.png") else null
        ).firstOrNull { it.exists() } ?: return null
        val bmp = decode(480, 270, Bitmap.Config.ARGB_8888) { FileInputStream(file) } ?: return null
        iconCache.put(pkg, bmp)
        return bmp
    }

    private fun wallpaperFile(): File? {
        val ext = getExternalFilesDir(null)
        return listOfNotNull(
            File(filesDir, "wallpaper.jpg"),
            if (ext != null) File(ext, "wallpaper.jpg") else null,
            if (ext != null) File(ext, "wallpaper.png") else null
        ).firstOrNull { it.exists() }
    }

    private fun applyWallpaper() {
        val videoText = prefs.getString("video_wallpaper_uri", null)
        if (!videoText.isNullOrBlank()) {
            try {
                val uri = Uri.parse(videoText)
                videoWallpaperView.setOnPreparedListener { player: MediaPlayer ->
                    player.isLooping = true
                    player.setVolume(0f, 0f)
                    if (!player.isPlaying) player.start()
                }
                videoWallpaperView.setOnErrorListener { _, _, _ ->
                    toast("Video wallpaper could not be played")
                    videoWallpaperView.visibility = View.GONE
                    wallpaperView.visibility = View.VISIBLE
                    true
                }
                videoWallpaperView.setVideoURI(uri)
                videoWallpaperView.visibility = View.VISIBLE
                wallpaperView.visibility = View.GONE
                wallBmp = null
                blurredWallpaper = null
                // Keep the existing blur layer clear; video decoding stays independent.
                blurView.setImageDrawable(null)
                allBg.setImageDrawable(null)
                bar.setBlur(null)
                return
            } catch (_: Exception) {
                prefs.edit().remove("video_wallpaper_uri").apply()
            }
        }

        videoWallpaperView.stopPlayback()
        videoWallpaperView.visibility = View.GONE
        wallpaperView.visibility = View.VISIBLE
        val file = wallpaperFile()
        val bmp = if (file != null) decode(1920, 1080, Bitmap.Config.RGB_565) { FileInputStream(file) } else null
        wallBmp = bmp
        if (bmp == null) {
            blurredWallpaper = null
            wallpaperView.setImageDrawable(null)
            blurView.setImageDrawable(null)
            allBg.setImageDrawable(null)
            bar.setBlur(null)
            return
        }
        wallpaperView.setImageBitmap(bmp)
        val bl = makeBlur(bmp)
        blurredWallpaper = bl
        blurView.setImageBitmap(bl)
        allBg.setImageBitmap(bl)
        bar.setBlur(bl)
    }

    // cheap blur: shrink the wallpaper to a tiny bitmap and box-blur it, it gets scaled back up on screen
    private fun makeBlur(src: Bitmap): Bitmap {
        val w = 96
        val h = maxOf(1, src.height * w / src.width)
        val small = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(px, w, h, 3) }
        small.setPixels(px, 0, w, 0, 0, w, h)
        return small
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var rs = 0
                var gs = 0
                var bs = 0
                var n = 0
                for (k in -r..r) {
                    val c = px[y * w + (x + k).coerceIn(0, w - 1)]
                    rs += (c shr 16) and 255
                    gs += (c shr 8) and 255
                    bs += c and 255
                    n++
                }
                tmp[y * w + x] = Color.rgb(rs / n, gs / n, bs / n)
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var rs = 0
                var gs = 0
                var bs = 0
                var n = 0
                for (k in -r..r) {
                    val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                    rs += (c shr 16) and 255
                    gs += (c shr 8) and 255
                    bs += c and 255
                    n++
                }
                px[y * w + x] = Color.rgb(rs / n, gs / n, bs / n)
            }
        }
    }
}
