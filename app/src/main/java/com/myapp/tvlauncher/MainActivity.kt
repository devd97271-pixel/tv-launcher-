package com.myapp.tvlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.LruCache
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

data class AppItem(val pkg: String, val label: String, val banner: Drawable?, val icon: Drawable?)

class Tile(val root: FrameLayout, val iv: ImageView)

class VH(val tile: Tile) : RecyclerView.ViewHolder(tile.root)

class MainActivity : Activity() {

    companion object {
        var firedThisProcess = false
        const val REQ_ICON = 1
        const val REQ_WALL = 2
        const val REQ_SAVER = 3
        const val MAX_FAVS = 6
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var blurView: ImageView
    private lateinit var labelView: TextView
    private lateinit var homeRow: LinearLayout
    private lateinit var gearView: ImageView
    private lateinit var allAppsLayer: FrameLayout
    private lateinit var allAppsRecycler: RecyclerView
    private lateinit var saverLayer: FrameLayout
    private lateinit var saverImage: ImageView
    private lateinit var saverClock: TextClock

    private val gridAdapter = GridAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private val iconCache = LruCache<String, Bitmap>(24)
    private var allItems: List<AppItem> = emptyList()
    private var lastSig = ""
    private var pendingIconPkg: String? = null
    private var dialogs = 0
    private var resumed = false
    private var saverShowing = false
    private var saverIndex = 0

    private val keyNames = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "RED", "GREEN", "YELLOW", "BLUE")
    private val fontNames = listOf("Thin", "Light", "Regular", "Medium", "Bold", "Black", "Condensed", "Serif", "Mono", "Casual", "Cursive", "Custom file")
    private val posNames = listOf("Center", "Bottom left", "Bottom right", "Top left", "Top right")
    private val idleValues = listOf(1, 3, 5, 10, 0)
    private val idleLabels = listOf("1 minute", "3 minutes", "5 minutes", "10 minutes", "Never")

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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private val screenW: Int get() = resources.displayMetrics.widthPixels
    private val screenH: Int get() = resources.displayMetrics.heightPixels
    private val panelW: Int get() = (screenW * 0.88f).toInt()
    private val gap: Int get() = dp(16)
    private val tileW: Int get() = (panelW - 2 * dp(28) - MAX_FAVS * gap) / MAX_FAVS
    private val tileH: Int get() = tileW * 9 / 16
    private val gridW: Int get() = (screenW - dp(80)) / 5 - dp(24)
    private val gridH: Int get() = gridW * 9 / 16

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        buildUi()
        applyWallpaper()
        maybeAutoStart()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        refresh(false)
        resetIdle()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        handler.removeCallbacks(idleRunnable)
        if (saverShowing) {
            saverShowing = false
            handler.removeCallbacks(saverRunnable)
            saverLayer.visibility = View.GONE
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (allAppsLayer.visibility == View.VISIBLE) hideAllApps()
    }

    // ---------------------------------------------------------------- UI

    private fun roundOutline(r: Int): ViewOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, r.toFloat())
        }
    }

    private fun circleBg(): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(Color.argb(70, 255, 255, 255))
        return g
    }

    private fun cardBg(focused: Boolean): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(58, 58, 66), Color.rgb(30, 30, 36))
        )
        g.cornerRadius = dp(16).toFloat()
        if (focused) g.setStroke(dp(3), Color.WHITE)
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

        val dim = View(this)
        dim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(70, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(150, 0, 0, 0))
        )
        root.addView(dim, FrameLayout.LayoutParams(-1, -1))

        // top right: clock + small settings icon
        val topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        val clock = TextClock(this)
        clock.format12Hour = "h:mm"
        clock.format24Hour = "HH:mm"
        clock.textSize = 22f
        clock.setTextColor(Color.WHITE)
        topBar.addView(clock)
        gearView = ImageView(this)
        gearView.setImageResource(android.R.drawable.ic_menu_preferences)
        gearView.setColorFilter(Color.WHITE)
        gearView.setPadding(dp(8), dp(8), dp(8), dp(8))
        gearView.isFocusable = true
        gearView.isClickable = true
        gearView.setOnClickListener { showSettings() }
        gearView.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.2f else 1f).scaleY(if (has) 1.2f else 1f).setDuration(120).start()
            v.background = if (has) circleBg() else null
        }
        val glp = LinearLayout.LayoutParams(dp(40), dp(40))
        glp.marginStart = dp(16)
        topBar.addView(gearView, glp)
        val tlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        tlp.setMargins(0, dp(28), dp(48), 0)
        root.addView(topBar, tlp)

        // bottom: app name + glass panel with 6 favourites
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.clipChildren = false

        labelView = TextView(this)
        labelView.textSize = 24f
        labelView.setTextColor(Color.WHITE)
        labelView.typeface = Typeface.DEFAULT_BOLD
        labelView.setShadowLayer(8f, 0f, 2f, Color.BLACK)
        labelView.setPadding(dp(10), 0, 0, dp(10))
        column.addView(labelView, LinearLayout.LayoutParams(-1, -2))

        val holder = FrameLayout(this)
        holder.clipChildren = false
        val glassClip = FrameLayout(this)
        glassClip.clipToOutline = true
        glassClip.outlineProvider = roundOutline(dp(34))
        blurView = ImageView(this)
        blurView.scaleType = ImageView.ScaleType.CENTER_CROP
        glassClip.addView(blurView, FrameLayout.LayoutParams(screenW, screenH))
        val tint = View(this)
        val tg = GradientDrawable()
        tg.cornerRadius = dp(34).toFloat()
        tg.setColor(Color.argb(48, 255, 255, 255))
        tg.setStroke(dp(1), Color.argb(80, 255, 255, 255))
        tint.background = tg
        glassClip.addView(tint, FrameLayout.LayoutParams(-1, -1))
        holder.addView(glassClip, FrameLayout.LayoutParams(-1, -1))

        homeRow = LinearLayout(this)
        homeRow.orientation = LinearLayout.HORIZONTAL
        homeRow.gravity = Gravity.CENTER
        homeRow.clipChildren = false
        homeRow.setPadding(dp(28), dp(26), dp(28), dp(26))
        holder.addView(homeRow, FrameLayout.LayoutParams(-1, -2))

        // keep the blurred wallpaper aligned with the real wallpaper behind the panel
        holder.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val a = IntArray(2)
            val b = IntArray(2)
            v.getLocationInWindow(a)
            root.getLocationInWindow(b)
            blurView.translationX = -(a[0] - b[0]).toFloat()
            blurView.translationY = -(a[1] - b[1]).toFloat()
        }

        column.addView(holder, LinearLayout.LayoutParams(-1, -2))
        val clp = FrameLayout.LayoutParams(panelW, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        clp.bottomMargin = dp(64)
        root.addView(column, clp)

        // all apps overlay
        allAppsLayer = FrameLayout(this)
        allAppsLayer.visibility = View.GONE
        allAppsLayer.isClickable = true
        allAppsLayer.setBackgroundColor(Color.argb(230, 12, 12, 20))
        val title = TextView(this)
        title.text = "All apps"
        title.textSize = 30f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD
        val ttlp = FrameLayout.LayoutParams(-2, -2)
        ttlp.setMargins(dp(56), dp(36), 0, 0)
        allAppsLayer.addView(title, ttlp)
        allAppsRecycler = RecyclerView(this)
        allAppsRecycler.layoutManager = GridLayoutManager(this, 5)
        allAppsRecycler.clipToPadding = false
        allAppsRecycler.clipChildren = false
        allAppsRecycler.setPadding(dp(40), dp(100), dp(40), dp(60))
        allAppsRecycler.adapter = gridAdapter
        allAppsLayer.addView(allAppsRecycler, FrameLayout.LayoutParams(-1, -1))
        val hint = TextView(this)
        hint.text = "Hold OK on an app for options  -  Back to close"
        hint.textSize = 16f
        hint.setTextColor(Color.argb(160, 255, 255, 255))
        val hlp = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        hlp.bottomMargin = dp(18)
        allAppsLayer.addView(hint, hlp)
        root.addView(allAppsLayer, FrameLayout.LayoutParams(-1, -1))

        // screensaver overlay
        saverLayer = FrameLayout(this)
        saverLayer.visibility = View.GONE
        saverLayer.isClickable = true
        saverLayer.setBackgroundColor(Color.BLACK)
        saverImage = ImageView(this)
        saverImage.scaleType = ImageView.ScaleType.CENTER_CROP
        saverLayer.addView(saverImage, FrameLayout.LayoutParams(-1, -1))
        saverClock = TextClock(this)
        saverClock.format12Hour = "h:mm"
        saverClock.format24Hour = "HH:mm"
        saverClock.textSize = 140f
        saverClock.setTextColor(Color.argb(215, 255, 255, 255))
        saverClock.setShadowLayer(24f, 0f, 4f, Color.argb(90, 0, 0, 0))
        saverLayer.addView(saverClock, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(saverLayer, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)
    }

    private fun makeTile(): Tile {
        val v = FrameLayout(this)
        v.isFocusable = true
        v.isClickable = true
        v.isLongClickable = true
        v.background = cardBg(false)
        v.clipToOutline = true
        v.outlineProvider = roundOutline(dp(16))
        val iv = ImageView(this)
        v.addView(iv, FrameLayout.LayoutParams(-1, -1))
        v.setOnFocusChangeListener { view, has ->
            view.animate()
                .scaleX(if (has) 1.12f else 1f)
                .scaleY(if (has) 1.12f else 1f)
                .translationZ(if (has) dp(10).toFloat() else 0f)
                .setDuration(130)
                .start()
            view.background = cardBg(has)
            if (has) (view.tag as? AppItem)?.let { labelView.text = nameOf(it) }
        }
        v.setOnClickListener { view ->
            (view.tag as? AppItem)?.let { launchPackage(it.pkg) }
        }
        v.setOnLongClickListener { view ->
            (view.tag as? AppItem)?.let { showOptions(it) }
            true
        }
        return Tile(v, iv)
    }

    private fun bindTile(t: Tile, item: AppItem) {
        val custom = customIcon(item.pkg)
        if (custom != null) {
            t.iv.scaleType = ImageView.ScaleType.CENTER_CROP
            t.iv.setPadding(0, 0, 0, 0)
            t.iv.setImageBitmap(custom)
        } else if (item.banner != null) {
            t.iv.scaleType = ImageView.ScaleType.CENTER_CROP
            t.iv.setPadding(0, 0, 0, 0)
            t.iv.setImageDrawable(item.banner)
        } else {
            t.iv.scaleType = ImageView.ScaleType.FIT_CENTER
            t.iv.setPadding(dp(24), dp(14), dp(24), dp(14))
            t.iv.setImageDrawable(item.icon)
        }
    }

    inner class GridAdapter : RecyclerView.Adapter<VH>() {
        var items: List<AppItem> = emptyList()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val t = makeTile()
            val lp = RecyclerView.LayoutParams(gridW, gridH)
            lp.setMargins(dp(12), dp(14), dp(12), dp(14))
            t.root.layoutParams = lp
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
        return seen.values.sortedBy { nameOf(it).lowercase() }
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
        gridAdapter.items = list
        gridAdapter.notifyDataSetChanged()
        rebuildHome(null)
        if (allAppsLayer.visibility == View.VISIBLE) {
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
            val t = makeTile()
            t.root.tag = item
            bindTile(t, item)
            val lp = LinearLayout.LayoutParams(tileW, tileH)
            lp.setMargins(gap / 2, 0, gap / 2, 0)
            homeRow.addView(t.root, lp)
        }
        if (allAppsLayer.visibility != View.VISIBLE) {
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
            toast("Already on the home screen")
            return
        }
        if (favs.size < MAX_FAVS) {
            favs.add(item.pkg)
            setFavs(favs, null)
            toast("Added to home screen")
            return
        }
        val names = favs.map { labelFor(it) }.toTypedArray()
        show(AlertDialog.Builder(this).setTitle("Home screen is full. Replace which app?").setItems(names) { _, w ->
            favs[w] = item.pkg
            setFavs(favs, null)
        })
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
        val pm = packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (i == null) {
            toast("App not found")
            return
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (allAppsLayer.visibility == View.VISIBLE) hideAllApps()
        try { startActivity(i) } catch (e: Exception) { toast("Could not open the app") }
    }

    private fun showAllApps() {
        allAppsLayer.visibility = View.VISIBLE
        allAppsRecycler.scrollToPosition(0)
        allAppsRecycler.post { allAppsRecycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    private fun hideAllApps() {
        allAppsLayer.visibility = View.GONE
        homeRow.getChildAt(0)?.requestFocus()
    }

    private fun refreshIcons() {
        iconCache.evictAll()
        gridAdapter.notifyItemRangeChanged(0, gridAdapter.itemCount)
        rebuildHome(null)
    }

    // ---------------------------------------------------------------- remote keys

    private fun keyName(code: Int): String? = when (code) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> (code - KeyEvent.KEYCODE_0).toString()
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> (code - KeyEvent.KEYCODE_NUMPAD_0).toString()
        KeyEvent.KEYCODE_PROG_RED -> "RED"
        KeyEvent.KEYCODE_PROG_GREEN -> "GREEN"
        KeyEvent.KEYCODE_PROG_YELLOW -> "YELLOW"
        KeyEvent.KEYCODE_PROG_BLUE -> "BLUE"
        else -> null
    }

    private fun handleKey(code: Int): Boolean {
        val name = keyName(code)
        if (name != null) {
            val pkg = prefs.getString("key_$name", null)
            if (pkg != null) {
                launchPackage(pkg)
                return true
            }
            return false
        }
        if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (allAppsLayer.visibility != View.VISIBLE && currentFocus !== gearView) {
                showAllApps()
                return true
            }
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            showSettings()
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
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && handleKey(e.keyCode)) return true
        if (e.keyCode == KeyEvent.KEYCODE_BACK) {
            if (e.action == KeyEvent.ACTION_DOWN && allAppsLayer.visibility == View.VISIBLE) hideAllApps()
            return true
        }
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

    // ---------------------------------------------------------------- screensaver

    private fun resetIdle() {
        handler.removeCallbacks(idleRunnable)
        val m = prefs.getInt("idle_min", 3)
        if (m > 0 && resumed && !saverShowing) handler.postDelayed(idleRunnable, m * 60_000L)
    }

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

    private fun applySaverClockStyle() {
        saverClock.typeface = clockTypeface()
        val lp = saverClock.layoutParams as FrameLayout.LayoutParams
        lp.gravity = posGravity(prefs.getInt("clock_pos", 0))
        lp.setMargins(dp(64), dp(48), dp(64), dp(48))
        saverClock.layoutParams = lp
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
        if (dialogs > 0) {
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

    // ---------------------------------------------------------------- dialogs

    private fun show(b: AlertDialog.Builder) {
        val d = b.create()
        dialogs++
        d.setOnDismissListener {
            dialogs--
            resetIdle()
        }
        d.show()
    }

    private fun showOptions(item: AppItem) {
        val inFav = item.pkg in favPkgs()
        val isAuto = prefs.getString("autostart", null) == item.pkg
        val opts = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        fun add(t: String, a: () -> Unit) {
            opts.add(t)
            acts.add(a)
        }
        if (inFav) {
            add("Remove from home screen") {
                setFavs(favPkgs().filter { it != item.pkg }, null)
            }
            add("Move left") { moveFav(item, -1) }
            add("Move right") { moveFav(item, 1) }
        } else {
            add("Add to home screen") { addFavourite(item) }
        }
        add("Rename") { showRename(item) }
        add("Change icon") { pickImage(REQ_ICON, item.pkg) }
        add("Reset icon and name") {
            File(filesDir, "icons/${item.pkg}.png").delete()
            prefs.edit().remove("name_${item.pkg}").apply()
            refreshIcons()
        }
        add("Assign remote button") { showKeyMap(item) }
        add(if (isAuto) "Remove auto-start" else "Set as auto-start app") {
            if (isAuto) {
                prefs.edit().remove("autostart").apply()
            } else {
                prefs.edit().putString("autostart", item.pkg).putInt("last_boot", bootCount()).apply()
            }
            toast(if (isAuto) "Auto-start removed" else "${nameOf(item)} will open at boot")
        }
        add("Hide app") {
            val set = HashSet(prefs.getStringSet("hidden", emptySet()) ?: emptySet())
            set.add(item.pkg)
            prefs.edit().putStringSet("hidden", set).apply()
            refresh(true)
        }
        show(AlertDialog.Builder(this).setTitle(nameOf(item)).setItems(opts.toTypedArray()) { _, w -> acts[w]() })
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
                refreshIcons()
            }
            .setNegativeButton("Cancel", null))
    }

    private fun showKeyMap(item: AppItem) {
        val labels = keyNames.map { k ->
            val cur = prefs.getString("key_$k", null)
            "Button $k" + (if (cur != null) "  (now: ${labelFor(cur)})" else "")
        } + "Remove all buttons of this app"
        show(AlertDialog.Builder(this).setTitle("Button for ${nameOf(item)}").setItems(labels.toTypedArray()) { _, w ->
            if (w < keyNames.size) {
                prefs.edit().putString("key_${keyNames[w]}", item.pkg).apply()
                toast("Button ${keyNames[w]} opens ${nameOf(item)}")
            } else {
                val e = prefs.edit()
                keyNames.forEach { k -> if (prefs.getString("key_$k", null) == item.pkg) e.remove("key_$k") }
                e.apply()
            }
        })
    }

    private fun showSettings() {
        val opts = arrayOf(
            "Change wallpaper",
            "Remove wallpaper",
            "Screensaver settings",
            "Restore hidden apps",
            "Clear all remote button assignments",
            "Turn off auto-start app"
        )
        show(AlertDialog.Builder(this).setTitle("Pixel TV settings").setItems(opts) { _, w ->
            when (w) {
                0 -> pickImage(REQ_WALL, null)
                1 -> {
                    File(filesDir, "wallpaper.jpg").delete()
                    applyWallpaper()
                }
                2 -> showSaverSettings()
                3 -> {
                    prefs.edit().remove("hidden").apply()
                    refresh(true)
                }
                4 -> {
                    val e = prefs.edit()
                    keyNames.forEach { k -> e.remove("key_$k") }
                    e.apply()
                }
                5 -> prefs.edit().remove("autostart").apply()
            }
        })
    }

    private fun showSaverSettings() {
        val idle = prefs.getInt("idle_min", 3)
        val idleIdx = idleValues.indexOf(idle).let { if (it < 0) 1 else it }
        val font = prefs.getInt("clock_font", 1)
        val pos = prefs.getInt("clock_pos", 0)
        val opts = arrayOf(
            "Start after: ${idleLabels[idleIdx]}",
            "Clock font: ${fontNames[font.coerceIn(0, fontNames.size - 1)]}",
            "Clock position: ${posNames[pos.coerceIn(0, posNames.size - 1)]}",
            "Add screensaver images",
            "Remove my screensaver images",
            "Preview now"
        )
        show(AlertDialog.Builder(this).setTitle("Screensaver").setItems(opts) { _, w ->
            when (w) {
                0 -> show(AlertDialog.Builder(this).setTitle("Start screensaver after")
                    .setItems(idleLabels.toTypedArray()) { _, i ->
                        prefs.edit().putInt("idle_min", idleValues[i]).apply()
                        resetIdle()
                    })
                1 -> show(AlertDialog.Builder(this).setTitle("Clock font")
                    .setItems(fontNames.toTypedArray()) { _, i ->
                        prefs.edit().putInt("clock_font", i).apply()
                        if (i == fontNames.size - 1) toast("Put your font file named clock_font.ttf in the app's files folder")
                    })
                2 -> show(AlertDialog.Builder(this).setTitle("Clock position")
                    .setItems(posNames.toTypedArray()) { _, i ->
                        prefs.edit().putInt("clock_pos", i).apply()
                    })
                3 -> pickImage(REQ_SAVER, null)
                4 -> {
                    File(filesDir, "saver").listFiles()?.forEach { it.delete() }
                    toast("Screensaver images removed")
                }
                5 -> handler.postDelayed({ showScreensaver() }, 300)
            }
        })
    }

    // ---------------------------------------------------------------- images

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
                val uri = uris[0]
                val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { contentResolver.openInputStream(uri) }
                if (bmp == null) {
                    toast("Could not open the image")
                    return
                }
                FileOutputStream(File(filesDir, "wallpaper.jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                applyWallpaper()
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
                    handler.post { toast("Added $n screensaver image(s)") }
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
        val file = wallpaperFile()
        if (file == null) {
            wallpaperView.setImageDrawable(null)
            blurView.setImageDrawable(null)
            return
        }
        val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { FileInputStream(file) }
        if (bmp == null) {
            wallpaperView.setImageDrawable(null)
            blurView.setImageDrawable(null)
            return
        }
        wallpaperView.setImageBitmap(bmp)
        blurView.setImageBitmap(makeBlur(bmp))
    }

    // cheap blur: shrink the wallpaper to a tiny bitmap and box-blur it, then it gets scaled back up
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
