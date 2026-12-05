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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

data class AppItem(
    val pkg: String,
    val label: String,
    val banner: Drawable?,
    val icon: Drawable?,
    val isSettings: Boolean = false
)

class VH(v: View, val iv: ImageView, val tv: TextView) : RecyclerView.ViewHolder(v)

class MainActivity : Activity() {

    companion object {
        var firedThisProcess = false
        const val REQ_ICON = 1
        const val REQ_WALL = 2
        const val SETTINGS_PKG = "__settings__"
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var labelView: TextView
    private lateinit var recycler: RecyclerView
    private val adapter = Adapter()
    private val handler = Handler(Looper.getMainLooper())
    private val iconCache = LruCache<String, Bitmap>(24)
    private var lastSig = ""
    private var pendingIconPkg: String? = null

    private val keyNames = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "RED", "GREEN", "YELLOW", "BLUE")

    private val autoRunnable = Runnable {
        prefs.getString("autostart", null)?.let { launchPackage(it) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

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
        refresh(false)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Launcher se back par kuch nahi hoga
    }

    // ---------------------------------------------------------------- UI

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
            intArrayOf(Color.argb(90, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(200, 0, 0, 0))
        )
        root.addView(dim, FrameLayout.LayoutParams(-1, -1))

        val clock = TextClock(this)
        clock.format12Hour = "h:mm a"
        clock.format24Hour = "HH:mm"
        clock.textSize = 26f
        clock.setTextColor(Color.WHITE)
        val clp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        clp.setMargins(0, dp(32), dp(56), 0)
        root.addView(clock, clp)

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.BOTTOM
        column.clipChildren = false
        column.clipToPadding = false

        labelView = TextView(this)
        labelView.textSize = 28f
        labelView.setTextColor(Color.WHITE)
        labelView.typeface = Typeface.DEFAULT_BOLD
        labelView.setShadowLayer(8f, 0f, 2f, Color.BLACK)
        labelView.setPadding(dp(60), 0, 0, dp(2))
        column.addView(labelView, LinearLayout.LayoutParams(-1, -2))

        recycler = RecyclerView(this)
        recycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recycler.clipChildren = false
        recycler.clipToPadding = false
        recycler.setPadding(dp(46), 0, dp(46), dp(36))
        recycler.setHasFixedSize(true)
        recycler.adapter = adapter
        column.addView(recycler, LinearLayout.LayoutParams(-1, -2))

        root.addView(column, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    private fun cardBg(focused: Boolean): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(58, 58, 66), Color.rgb(30, 30, 36))
        )
        g.cornerRadius = dp(18).toFloat()
        if (focused) g.setStroke(dp(3), Color.WHITE)
        return g
    }

    inner class Adapter : RecyclerView.Adapter<VH>() {
        var items: List<AppItem> = emptyList()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = FrameLayout(parent.context)
            val lp = RecyclerView.LayoutParams(dp(240), dp(135))
            lp.setMargins(dp(14), dp(24), dp(14), dp(24))
            v.layoutParams = lp
            v.isFocusable = true
            v.isClickable = true
            v.isLongClickable = true
            v.background = cardBg(false)
            v.clipToOutline = true
            v.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(18).toFloat())
                }
            }
            val iv = ImageView(parent.context)
            v.addView(iv, FrameLayout.LayoutParams(-1, -1))
            val tv = TextView(parent.context)
            tv.text = "Settings"
            tv.textSize = 22f
            tv.setTextColor(Color.WHITE)
            tv.gravity = Gravity.CENTER
            tv.visibility = View.GONE
            v.addView(tv, FrameLayout.LayoutParams(-1, -1))

            v.setOnFocusChangeListener { view, has ->
                view.animate()
                    .scaleX(if (has) 1.14f else 1f)
                    .scaleY(if (has) 1.14f else 1f)
                    .translationZ(if (has) dp(12).toFloat() else 0f)
                    .setDuration(140)
                    .start()
                view.background = cardBg(has)
                if (has) (view.tag as? AppItem)?.let { labelView.text = it.label }
            }
            v.setOnClickListener { view ->
                (view.tag as? AppItem)?.let { if (it.isSettings) showSettings() else launchPackage(it.pkg) }
            }
            v.setOnLongClickListener { view ->
                (view.tag as? AppItem)?.let { showOptions(it) }
                true
            }
            return VH(v, iv, tv)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val item = items[position]
            h.itemView.tag = item
            if (item.isSettings) {
                h.iv.setImageDrawable(null)
                h.tv.visibility = View.VISIBLE
                return
            }
            h.tv.visibility = View.GONE
            val custom = customIcon(item.pkg)
            if (custom != null) {
                h.iv.scaleType = ImageView.ScaleType.CENTER_CROP
                h.iv.setPadding(0, 0, 0, 0)
                h.iv.setImageBitmap(custom)
            } else if (item.banner != null) {
                h.iv.scaleType = ImageView.ScaleType.CENTER_CROP
                h.iv.setPadding(0, 0, 0, 0)
                h.iv.setImageDrawable(item.banner)
            } else {
                h.iv.scaleType = ImageView.ScaleType.FIT_CENTER
                h.iv.setPadding(dp(34), dp(24), dp(34), dp(24))
                h.iv.setImageDrawable(item.icon)
            }
        }

        override fun getItemCount() = items.size
    }

    // ---------------------------------------------------------------- apps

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
        val sorted = seen.values.sortedWith(
            compareBy<AppItem>({ val i = order.indexOf(it.pkg); if (i < 0) Int.MAX_VALUE else i }, { it.label.lowercase() })
        )
        return sorted + AppItem(SETTINGS_PKG, "Settings", null, null, true)
    }

    private fun refresh(force: Boolean) {
        val list = queryApps()
        val sig = list.joinToString(",") { it.pkg }
        if (!force && sig == lastSig) return
        lastSig = sig
        adapter.items = list
        adapter.notifyDataSetChanged()
        recycler.post { recycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    private fun labelFor(pkg: String): String =
        adapter.items.firstOrNull { it.pkg == pkg }?.label ?: pkg

    private fun launchPackage(pkg: String) {
        val pm = packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (i == null) {
            toast("App nahi mila")
            return
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(i) } catch (e: Exception) { toast("App khul nahi paya") }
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

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        cancelAutoStart()
        if (event.repeatCount == 0) {
            val name = keyName(keyCode)
            if (name != null) {
                val pkg = prefs.getString("key_$name", null)
                if (pkg != null) {
                    launchPackage(pkg)
                    return true
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.onKeyDown(keyCode, event)
    }

    // ---------------------------------------------------------------- auto start

    private fun bootCount(): Int = try {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (e: Exception) { -1 }

    private fun maybeAutoStart() {
        val pkg = prefs.getString("autostart", null) ?: return
        if (firedThisProcess) return
        firedThisProcess = true
        val boot = bootCount()
        val isBoot = if (boot >= 0) boot != prefs.getInt("last_boot", -2)
        else SystemClock.elapsedRealtime() < 120_000
        if (boot >= 0) prefs.edit().putInt("last_boot", boot).apply()
        if (!isBoot) return
        toast("Auto-start: 6 second mein khulega. Rokne ke liye koi bhi button dabao")
        handler.postDelayed(autoRunnable, 6000)
    }

    private fun cancelAutoStart() = handler.removeCallbacks(autoRunnable)

    // ---------------------------------------------------------------- dialogs

    private fun showOptions(item: AppItem) {
        if (item.isSettings) { showSettings(); return }
        val isAuto = prefs.getString("autostart", null) == item.pkg
        val opts = arrayOf(
            "Button map karo",
            if (isAuto) "Auto-start hatao" else "Isko auto-start banao",
            "Icon badlo",
            "Icon reset karo",
            "Sabse aage laao",
            "Hide karo"
        )
        AlertDialog.Builder(this).setTitle(item.label).setItems(opts) { _, w ->
            when (w) {
                0 -> showKeyMap(item)
                1 -> {
                    if (isAuto) prefs.edit().remove("autostart").apply()
                    else prefs.edit().putString("autostart", item.pkg).putInt("last_boot", bootCount()).apply()
                    toast(if (isAuto) "Auto-start hata diya" else "${item.label} ab boot par khulega")
                }
                2 -> pickImage(REQ_ICON, item.pkg)
                3 -> {
                    File(filesDir, "icons/${item.pkg}.png").delete()
                    iconCache.remove(item.pkg)
                    adapter.notifyDataSetChanged()
                }
                4 -> {
                    val order = (prefs.getString("order", "") ?: "").split(",").filter { it.isNotEmpty() && it != item.pkg }
                    prefs.edit().putString("order", (listOf(item.pkg) + order).joinToString(",")).apply()
                    refresh(true)
                }
                5 -> {
                    val set = HashSet(prefs.getStringSet("hidden", emptySet()) ?: emptySet())
                    set.add(item.pkg)
                    prefs.edit().putStringSet("hidden", set).apply()
                    refresh(true)
                }
            }
        }.show()
    }

    private fun showKeyMap(item: AppItem) {
        val labels = keyNames.map { k ->
            val cur = prefs.getString("key_$k", null)
            "Button $k" + (if (cur != null) "  (abhi: ${labelFor(cur)})" else "")
        } + "Is app ke saare buttons hatao"
        AlertDialog.Builder(this).setTitle("${item.label} ke liye button").setItems(labels.toTypedArray()) { _, w ->
            if (w < keyNames.size) {
                prefs.edit().putString("key_${keyNames[w]}", item.pkg).apply()
                toast("Button ${keyNames[w]} -> ${item.label}")
            } else {
                val e = prefs.edit()
                keyNames.forEach { k -> if (prefs.getString("key_$k", null) == item.pkg) e.remove("key_$k") }
                e.apply()
            }
        }.show()
    }

    private fun showSettings() {
        val opts = arrayOf(
            "Wallpaper badlo",
            "Wallpaper hatao",
            "Hide kiye hue apps wapas lao",
            "Auto-start band karo",
            "Saare button mapping hatao"
        )
        AlertDialog.Builder(this).setTitle("Settings").setItems(opts) { _, w ->
            when (w) {
                0 -> pickImage(REQ_WALL, null)
                1 -> {
                    File(filesDir, "wallpaper.jpg").delete()
                    applyWallpaper()
                }
                2 -> { prefs.edit().remove("hidden").apply(); refresh(true) }
                3 -> prefs.edit().remove("autostart").apply()
                4 -> {
                    val e = prefs.edit()
                    keyNames.forEach { k -> e.remove("key_$k") }
                    e.apply()
                }
            }
        }.show()
    }

    // ---------------------------------------------------------------- images

    private fun pickImage(req: Int, pkg: String?) {
        pendingIconPkg = pkg
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            startActivityForResult(i, req)
        } catch (e: ActivityNotFoundException) {
            val dir = getExternalFilesDir(if (req == REQ_ICON) "icons" else null)?.absolutePath ?: "(storage nahi mila)"
            val name = if (req == REQ_ICON) "$pkg.png" else "wallpaper.jpg"
            toast("File picker nahi hai. Ye file USB/ADB se yahan rakho: $dir/$name")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        if (requestCode == REQ_ICON) {
            val pkg = pendingIconPkg ?: return
            val bmp = decode(480, 270, Bitmap.Config.ARGB_8888) { contentResolver.openInputStream(uri) }
            if (bmp == null) { toast("Image nahi khuli"); return }
            val dir = File(filesDir, "icons")
            dir.mkdirs()
            FileOutputStream(File(dir, "$pkg.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            iconCache.remove(pkg)
            adapter.notifyDataSetChanged()
        } else if (requestCode == REQ_WALL) {
            val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { contentResolver.openInputStream(uri) }
            if (bmp == null) { toast("Image nahi khuli"); return }
            FileOutputStream(File(filesDir, "wallpaper.jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            applyWallpaper()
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

    private fun applyWallpaper() {
        val ext = getExternalFilesDir(null)
        val file = listOfNotNull(
            File(filesDir, "wallpaper.jpg"),
            if (ext != null) File(ext, "wallpaper.jpg") else null,
            if (ext != null) File(ext, "wallpaper.png") else null
        ).firstOrNull { it.exists() }
        if (file == null) {
            wallpaperView.setImageDrawable(null)
            return
        }
        val bmp = decode(1920, 1080, Bitmap.Config.RGB_565) { FileInputStream(file) }
        wallpaperView.setImageBitmap(bmp)
    }
}
