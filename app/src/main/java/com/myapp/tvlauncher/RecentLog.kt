package com.myapp.tvlauncher

import android.content.Context

object RecentLog {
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
