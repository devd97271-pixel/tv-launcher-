package com.myapp.tvlauncher

import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.widget.FrameLayout
import android.widget.ImageView

// tile look: brand-coloured glass tile with the app logo big in the middle (like tvOS)
object TileArt {
    private val colors = HashMap<String, Int>()

    private fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )

    private fun dark(r: Int): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(62, 62, 72), Color.rgb(24, 24, 30))
        )
        g.cornerRadius = r.toFloat()
        return g
    }

    private fun brand(base: Int, r: Int, up: Float, down: Float): GradientDrawable {
        val g = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(mix(base, Color.WHITE, up), mix(base, Color.BLACK, down))
        )
        g.cornerRadius = r.toFloat()
        return g
    }

    // average colour of a drawable (ignores transparent pixels), null if it is mostly transparent
    private fun avg(d: Drawable): Int? {
        try {
            val n = 12
            val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val dd = d.constantState?.newDrawable()?.mutate() ?: d
            dd.setBounds(0, 0, n, n)
            dd.draw(c)
            var r = 0L
            var g = 0L
            var b = 0L
            var cnt = 0
            for (y in 0 until n) {
                for (x in 0 until n) {
                    val p = bmp.getPixel(x, y)
                    if (Color.alpha(p) < 200) continue
                    r += Color.red(p)
                    g += Color.green(p)
                    b += Color.blue(p)
                    cnt++
                }
            }
            if (cnt < n * n / 2) return null
            return Color.rgb((r / cnt).toInt(), (g / cnt).toInt(), (b / cnt).toInt())
        } catch (e: Exception) {
            return null
        }
    }

    // most common opaque colour in a ring near the edge of a normal (non adaptive) icon
    private fun edgeColor(pkg: String, icon: Drawable?): Int {
        colors[pkg]?.let { return it }
        var result = Color.rgb(40, 40, 48)
        if (icon != null) {
            try {
                val n = 40
                val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val d = icon.constantState?.newDrawable()?.mutate() ?: icon
                d.setBounds(0, 0, n, n)
                d.draw(c)
                val px = IntArray(n * n)
                bmp.getPixels(px, 0, n, 0, 0, n, n)
                val buckets = HashMap<Int, IntArray>()
                var total = 0
                for (y in 0 until n) {
                    for (x in 0 until n) {
                        val e = minOf(minOf(x, n - 1 - x), minOf(y, n - 1 - y))
                        if (e < 3 || e > 6) continue
                        val p = px[y * n + x]
                        if (Color.alpha(p) < 230) continue
                        val key = (Color.red(p) shr 5) * 64 + (Color.green(p) shr 5) * 8 + (Color.blue(p) shr 5)
                        val b = buckets.getOrPut(key) { IntArray(4) }
                        b[0]++
                        b[1] += Color.red(p)
                        b[2] += Color.green(p)
                        b[3] += Color.blue(p)
                        total++
                    }
                }
                if (total >= 120) {
                    val best = buckets.values.maxByOrNull { it[0] }
                    if (best != null) result = Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0])
                }
            } catch (e: Exception) {
            }
        }
        colors[pkg] = result
        return result
    }

    // adaptive icon: (colour of the background layer, logo layer)
    @TargetApi(26)
    private fun adaptive(pkg: String, icon: Drawable): Pair<Int, Drawable>? {
        if (icon !is AdaptiveIconDrawable) return null
        val bg = icon.background ?: return null
        val fg = icon.foreground ?: return null
        val key = "ad:$pkg"
        val col = colors[key] ?: (avg(bg) ?: return null)
        colors[key] = col
        return Pair(col, fg)
    }

    fun apply(
        ctx: Context, root: FrameLayout, iv: ImageView, pkg: String,
        banner: Drawable?, icon: Drawable?, custom: Bitmap?,
        tileH: Int, style: String, radiusPx: Int
    ) {
        iv.scaleX = 1f
        iv.scaleY = 1f
        if (custom != null) {
            root.background = dark(radiusPx)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setPadding(0, 0, 0, 0)
            iv.setImageBitmap(custom)
            return
        }
        if (banner != null && style == "banners") {
            root.background = dark(radiusPx)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setPadding(0, 0, 0, 0)
            iv.setImageDrawable(banner)
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && icon != null) {
            val ad = adaptive(pkg, icon)
            if (ad != null) {
                root.background = brand(ad.first, radiusPx, 0.16f, 0.14f)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                iv.setPadding(0, 0, 0, 0)
                iv.scaleX = 1.15f
                iv.scaleY = 1.15f
                iv.setImageDrawable(ad.second.constantState?.newDrawable()?.mutate() ?: ad.second)
                return
            }
        }
        root.background = brand(edgeColor(pkg, icon ?: banner), radiusPx, 0.07f, 0.07f)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        val pad = tileH * 7 / 100
        iv.setPadding(pad, pad, pad, pad)
        iv.setImageDrawable(icon ?: banner)
    }
}

// apps opened from Pixel TV, newest first (no permission needed)
object RecentLog {object RecentLog {
    private const val PREF = "launcher"
    private const val KEY = "recent_pkgs"
    private const val MAX_ITEMS = 12

    fun log(ctx: Context, pkg: String) {
        if (pkg.isBlank() || pkg == ctx.packageName || pkg.startsWith("folder:")) return
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val cur = list(ctx).filter { it != pkg }.toMutableList()
        cur.add(0, pkg)
        prefs.edit().putString(KEY, cur.take(MAX_ITEMS).joinToString(",")).apply()
    }

    fun list(ctx: Context): List<String> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun remove(ctx: Context, pkg: String) {
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val cur = list(ctx).filter { it != pkg }
        prefs.edit().putString(KEY, cur.joinToString(",")).apply()
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

    private fun sp(ctx: Context) = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    private fun raw(ctx: Context): MutableList<String> =
        (sp(ctx).getString("recent_log", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableList()

    private fun save(ctx: Context, l: List<String>) {
        sp(ctx).edit().putString("recent_log", l.take(12).joinToString(",")).apply()
    }

    fun log(ctx: Context, pkg: String) {
        if (pkg == ctx.packageName) return
        val l = raw(ctx)
        l.remove(pkg)
        l.add(0, pkg)
        save(ctx, l)
    }

    fun apps(ctx: Context): List<String> {
        val launchable = Ui.apps(ctx).map { it.first }.toSet()
        return raw(ctx).filter { it in launchable }
    }

    fun forget(ctx: Context, pkg: String) {
        val l = raw(ctx)
        l.remove(pkg)
        save(ctx, l)
    }

    fun clear(ctx: Context) {
        save(ctx, emptyList())
    }
}
