package com.simpletapper.app

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("tapper", Context.MODE_PRIVATE)

    fun count(c: Context) = sp(c).getInt("count", 2).coerceIn(2, 4)
    fun setCount(c: Context, n: Int) = sp(c).edit().putInt("count", n).apply()

    fun x(c: Context, i: Int) = sp(c).getInt("x$i", -1)
    fun y(c: Context, i: Int) = sp(c).getInt("y$i", -1)
    fun setPos(c: Context, i: Int, x: Int, y: Int) =
        sp(c).edit().putInt("x$i", x).putInt("y$i", y).apply()

    fun resetPositions(c: Context) {
        val e = sp(c).edit()
        for (i in 0..3) e.remove("x$i").remove("y$i")
        e.apply()
    }

    fun popupMode(c: Context) = sp(c).getBoolean("popup", false)
    fun setPopupMode(c: Context, v: Boolean) = sp(c).edit().putBoolean("popup", v).apply()

    fun seconds(c: Context, i: Int) = sp(c).getInt("sec$i", 5)
    fun setSeconds(c: Context, i: Int, s: Int) = sp(c).edit().putInt("sec$i", s).apply()
}
