package com.myapp.tvlauncher

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Folder(val id: String, var name: String, val apps: MutableList<String>)

object Folders {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    fun load(ctx: Context): MutableList<Folder> {
        val out = ArrayList<Folder>()
        try {
            val arr = JSONArray(sp(ctx).getString("folders_json", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val a = o.getJSONArray("apps")
                val apps = ArrayList<String>()
                for (j in 0 until a.length()) apps.add(a.getString(j))
                out.add(Folder(o.getString("id"), o.getString("name"), apps))
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun save(ctx: Context, list: List<Folder>) {
        val arr = JSONArray()
        for (f in list) {
            if (f.apps.isEmpty()) continue
            val o = JSONObject()
            o.put("id", f.id)
            o.put("name", f.name)
            o.put("apps", JSONArray(f.apps))
            arr.put(o)
        }
        sp(ctx).edit().putString("folders_json", arr.toString()).apply()
    }

    fun find(ctx: Context, id: String): Folder? = load(ctx).firstOrNull { it.id == id }

    fun create(ctx: Context, name: String, pkg: String) {
        val list = load(ctx)
        for (f in list) f.apps.remove(pkg)
        list.add(Folder("f" + System.currentTimeMillis(), name, arrayListOf(pkg)))
        save(ctx, list)
    }

    fun move(ctx: Context, pkg: String, folderId: String?) {
        val list = load(ctx)
        for (f in list) f.apps.remove(pkg)
        if (folderId != null) list.firstOrNull { it.id == folderId }?.apps?.add(pkg)
        save(ctx, list)
    }

    fun rename(ctx: Context, id: String, name: String) {
        val list = load(ctx)
        list.firstOrNull { it.id == id }?.name = name
        save(ctx, list)
    }

    fun delete(ctx: Context, id: String) {
        val list = load(ctx)
        list.removeAll { it.id == id }
        save(ctx, list)
    }

    fun compose(ctx: Context, apps: List<AppItem>): List<AppItem> {
        val folders = load(ctx)
        val present = apps.map { it.pkg }.toSet()
        val inFolder = HashSet<String>()
        for (f in folders) inFolder.addAll(f.apps)
        val out = ArrayList<AppItem>()
        for (a in apps) if (a.pkg !in inFolder) out.add(a)
        for (f in folders) {
            if (f.apps.any { it in present }) out.add(AppItem("folder:" + f.id, f.name, null, null))
        }
        val prefs = sp(ctx)
        val order = (prefs.getString("order", "") ?: "").split(",").filter { it.isNotEmpty() }
        return out.sortedWith(
            compareBy<AppItem>(
                { val i = order.indexOf(it.pkg); if (i < 0) Int.MAX_VALUE else i },
                { (prefs.getString("name_" + it.pkg, null) ?: it.label).lowercase() }
            )
        )
    }
}

object FolderUi {

    private fun roundOutlineProvider(r: Int): ViewOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, r.toFloat())
        }
    }

    private fun glassMenu(act: Activity, title: String, items: List<MenuItem>) {
        val d = Dialog(act)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card = LinearLayout(act)
        card.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.cornerRadius = act.px(26).toFloat()
        bg.setColor(Color.argb(242, 28, 30, 38))
        bg.setStroke(act.px(1), Color.argb(80, 255, 255, 255))
        card.background = bg
        card.setPadding(act.px(12), act.px(16), act.px(12), act.px(12))
        val t = TextView(act)
        t.text = title
        t.textSize = 20f
        t.setTextColor(Color.argb(200, 255, 255, 255))
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(act.px(16), 0, act.px(16), act.px(10))
        card.addView(t, LinearLayout.LayoutParams(-1, -2))
        val list = LinearLayout(act)
        list.orientation = LinearLayout.VERTICAL
        var first: View? = null
        for (mi in items) {
            val row = TextView(act)
            row.text = mi.text
            row.textSize = 20f
            val normal = if (mi.danger) Color.rgb(255, 105, 97) else Color.WHITE
            row.setTextColor(normal)
            row.setPadding(act.px(16), act.px(12), act.px(16), act.px(12))
            row.isFocusable = true
            row.isClickable = true
            row.setOnFocusChangeListener { v, has ->
                val tv = v as TextView
                if (has) {
                    val pill = GradientDrawable()
                    pill.cornerRadius = act.px(16).toFloat()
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
            lp.bottomMargin = act.px(4)
            list.addView(row, lp)
            if (first == null) first = row
        }
        val sv = ScrollView(act)
        sv.addView(list)
        card.addView(sv, LinearLayout.LayoutParams(-1, -2))
        d.setContentView(card)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(act.px(440), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        d.show()
        first?.requestFocus()
    }

    private fun tileSize(act: Activity): Pair<Int, Int> {
        val panelW = (act.resources.displayMetrics.widthPixels * 0.90f).toInt()
        val gap = act.px(10)
        val w = (panelW - 2 * act.px(14) - 6 * gap) / 6
        return Pair(w, w * 6 / 10)
    }

    private fun labelOf(act: Activity, pkg: String): String {
        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        prefs.getString("name_$pkg", null)?.takeIf { it.isNotBlank() }?.let { return it }
        return try {
            val pm = act.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun ring(act: Activity): GradientDrawable {
        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val g = GradientDrawable()
        g.cornerRadius = act.px(16).toFloat()
        if (prefs.getBoolean("focus_outline", true)) {
            g.setStroke(act.px(prefs.getInt("outline_dp", 3)), Color.WHITE)
        }
        return g
    }

    private fun askText(act: Activity, title: String, current: String, onOk: (String) -> Unit) {
        val et = EditText(act)
        et.setText(current)
        et.setSelectAllOnFocus(true)
        et.setSingleLine()
        AlertDialog.Builder(act).setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ ->
                val v = et.text.toString().trim()
                if (v.isNotEmpty()) onOk(v)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun bind(act: Activity, t: Tile, item: AppItem) {
        t.caption?.text = item.label
        val f = Folders.find(act, item.pkg.removePrefix("folder:"))
        val (w, h) = tileSize(act)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(90, 255, 255, 255)
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), act.px(16).toFloat(), act.px(16).toFloat(), p)
        if (f != null) {
            val pm = act.packageManager
            val cols = 3
            val rows = 2
            val pad = h * 0.12f
            val cell = minOf((w - pad * 2) / cols, (h - pad * 2) / rows)
            val startX = (w - cell * cols) / 2f
            val startY = (h - cell * rows) / 2f
            var n = 0
            for (pkg in f.apps) {
                if (n >= cols * rows) break
                val d: Drawable? = try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null }
                if (d == null) continue
                val dd = d.constantState?.newDrawable()?.mutate() ?: d
                val x = startX + (n % cols) * cell
                val y = startY + (n / cols) * cell
                val m = cell * 0.1f
                dd.setBounds((x + m).toInt(), (y + m).toInt(), (x + cell - m).toInt(), (y + cell - m).toInt())
                dd.draw(c)
                n++
            }
        }
        t.iv.scaleType = ImageView.ScaleType.FIT_XY
        t.iv.setPadding(0, 0, 0, 0)
        t.iv.setImageBitmap(bmp)
    }

    fun folderMenu(act: Activity, item: AppItem, onMove: () -> Unit, onChanged: () -> Unit): List<MenuItem> {
        val id = item.pkg.removePrefix("folder:")
        val m = ArrayList<MenuItem>()
        m.add(MenuItem("Open") { open(act, item.pkg, onChanged) })
        m.add(MenuItem("Move tile") { onMove() })
        m.add(MenuItem("Rename Folder") {
            askText(act, "Folder Name", item.label) { name ->
                Folders.rename(act, id, name)
                onChanged()
            }
        })
        m.add(MenuItem("Delete Folder", true) {
            Folders.delete(act, id)
            onChanged()
        })
        return m
    }

    fun addAppItems(act: Activity, item: AppItem, m: MutableList<MenuItem>, onChanged: () -> Unit) {
        val folders = Folders.load(act)
        val current = folders.firstOrNull { item.pkg in it.apps }
        for (f in folders) {
            if (current != null && current.id == f.id) continue
            m.add(MenuItem("Move to \u201C" + f.name + "\u201D") {
                Folders.move(act, item.pkg, f.id)
                onChanged()
            })
        }
        m.add(MenuItem("New Folder\u2026") {
            askText(act, "Folder Name", "") { name ->
                Folders.create(act, name, item.pkg)
                onChanged()
            }
        })
        if (current != null) {
            m.add(MenuItem("Remove from folder") {
                Folders.move(act, item.pkg, null)
                onChanged()
            })
        }
    }

    private fun applyIcon(act: Activity, iv: ImageView, pkg: String, tileH: Int) {
        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val custom = File(act.filesDir, "icons/$pkg.png")
        if (custom.exists()) {
            val b = BitmapFactory.decodeFile(custom.absolutePath)
            if (b != null) {
                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                iv.setPadding(0, 0, 0, 0)
                iv.setImageBitmap(b)
                return
            }
        }
        val pm = act.packageManager
        val banner: Drawable? = try { pm.getApplicationBanner(pkg) } catch (e: Exception) { null }
        if (banner != null && prefs.getString("icon_style", "banners") == "banners") {
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setPadding(0, 0, 0, 0)
            iv.setImageDrawable(banner)
        } else {
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = tileH * 18 / 100
            iv.setPadding(pad, pad, pad, pad)
            iv.setImageDrawable(try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null })
        }
    }

    private class FVH(val cell: View, val card: FrameLayout, val iv: ImageView, val cap: TextView) :
        RecyclerView.ViewHolder(cell)

    private class FAdapter(
        val act: Activity,
        val items: List<Pair<String, String>>,
        val tw: Int,
        val th: Int,
        val onOpen: (String) -> Unit,
        val onMenu: (String) -> Unit
    ) : RecyclerView.Adapter<FVH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FVH {
            val cell = FrameLayout(act)
            cell.clipChildren = false
            val card = FrameLayout(act)
            card.isFocusable = true
            card.isClickable = true
            card.isLongClickable = true
            val bg = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(62, 62, 72), Color.rgb(24, 24, 30))
            )
            bg.cornerRadius = act.px(16).toFloat()
            card.background = bg
            card.clipToOutline = true
            card.outlineProvider = roundOutlineProvider(act.px(16))
            val iv = ImageView(act)
            card.addView(iv, FrameLayout.LayoutParams(-1, -1))
            cell.addView(card, FrameLayout.LayoutParams(tw, th))

            val cap = TextView(act)
            cap.textSize = 15f
            cap.setTextColor(Color.WHITE)
            cap.gravity = Gravity.CENTER
            cap.setSingleLine()
            cap.ellipsize = android.text.TextUtils.TruncateAt.END
            cap.alpha = 0f
            val cl = FrameLayout.LayoutParams(tw, -2)
            cl.topMargin = th + act.px(10)
            cell.addView(cap, cl)

            card.setOnFocusChangeListener { v, has ->
                v.animate().scaleX(if (has) 1.12f else 1f).scaleY(if (has) 1.12f else 1f).setDuration(130).start()
                card.foreground = if (has) ring(act) else null
                cap.animate().alpha(if (has) 1f else 0f).setDuration(120).start()
            }
            card.setOnClickListener { v -> (v.tag as? String)?.let { onOpen(it) } }
            card.setOnLongClickListener { v ->
                (v.tag as? String)?.let { onMenu(it) }
                true
            }
            val lp = RecyclerView.LayoutParams(tw, th + act.px(44))
            lp.setMargins(act.px(5), act.px(4), act.px(5), act.px(8))
            cell.layoutParams = lp
            return FVH(cell, card, iv, cap)
        }

        override fun onBindViewHolder(h: FVH, position: Int) {
            val (pkg, label) = items[position]
            h.card.tag = pkg
            h.cap.text = label
            applyIcon(act, h.iv, pkg, th)
        }

        override fun getItemCount() = items.size
    }

    fun open(act: Activity, folderPkg: String, onChanged: () -> Unit) {
        val folder = Folders.find(act, folderPkg.removePrefix("folder:")) ?: return
        val prefs = act.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val full = prefs.getString("folder_mode", "full") == "full"
        val launchable = Ui.apps(act).map { it.first }.toSet()
        val items = ArrayList<Pair<String, String>>()
        for (p in folder.apps) {
            if (p in launchable) items.add(Pair(p, labelOf(act, p)))
        }
        if (items.isEmpty()) return
        val (tw, th) = tileSize(act)

        val d = object : Dialog(act, android.R.style.Theme_Translucent_NoTitleBar) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                (act as? MainActivity)?.userActive()
                return super.dispatchKeyEvent(e)
            }
        }

        val onMenu: (String) -> Unit = { pkg ->
            val m = ArrayList<MenuItem>()
            m.add(MenuItem("Open") {
                d.dismiss()
                Ui.launchApp(act, pkg)
            })
            m.add(MenuItem("Remove from folder") {
                Folders.move(act, pkg, null)
                d.dismiss()
                onChanged()
            })
            m.add(MenuItem("App Info") {
                try {
                    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    act.startActivity(i)
                } catch (e: Exception) {
                }
            })
            m.add(MenuItem("Uninstall", true) {
                try {
                    val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    act.startActivity(i)
                } catch (e: Exception) {
                }
            })
            glassMenu(act, labelOf(act, pkg), m)
        }

        val root = FrameLayout(act)
        root.setBackgroundColor(Color.argb(if (full) 228 else 150, 8, 8, 14))
        val title = TextView(act)
        title.text = folder.name
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD

        val cols = if (full) 6 else 4
        val rv = RecyclerView(act)
        rv.layoutManager = GridLayoutManager(act, cols)
        rv.clipToPadding = false
        rv.clipChildren = false
        rv.setPadding(act.px(14), act.px(14), act.px(14), act.px(40))
        rv.adapter = FAdapter(act, items, tw, th, { pkg ->
            d.dismiss()
            Ui.launchApp(act, pkg)
        }, onMenu)

        if (full) {
            title.textSize = 30f
            val tl = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
            tl.setMargins(act.px(56), act.px(36), 0, 0)
            root.addView(title, tl)
            val panelW = (act.resources.displayMetrics.widthPixels * 0.90f).toInt()
            val rl = FrameLayout.LayoutParams(panelW, -1, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            rl.topMargin = act.px(100)
            root.addView(rv, rl)
        } else {
            title.textSize = 22f
            val panel = LinearLayout(act)
            panel.orientation = LinearLayout.VERTICAL
            val pb = GradientDrawable()
            pb.cornerRadius = act.px(30).toFloat()
            pb.setColor(Color.argb(240, 28, 30, 38))
            pb.setStroke(act.px(1), Color.argb(80, 255, 255, 255))
            panel.background = pb
            panel.setPadding(act.px(20), act.px(20), act.px(20), act.px(10))
            val tl = LinearLayout.LayoutParams(-2, -2)
            tl.leftMargin = act.px(14)
            panel.addView(title, tl)
            val rows = minOf((items.size + cols - 1) / cols, 3)
            val rvH = rows * (th + act.px(44) + act.px(12)) + act.px(54)
            panel.addView(rv, LinearLayout.LayoutParams(-1, rvH))
            val pw = cols * (tw + act.px(10)) + act.px(28) + act.px(40)
            root.addView(panel, FrameLayout.LayoutParams(pw, -2, Gravity.CENTER))
        }

        d.setContentView(root)
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        d.show()
        rv.post { rv.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }
}
