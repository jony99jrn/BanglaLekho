package com.jrn.shobdo

import android.content.Context

/** Tiny wrapper around SharedPreferences: the keyboard and the setup screen share these. */
object Prefs {
    private const val FILE = "shobdo_prefs"

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 0 = Desh (green), 1 = Night */
    fun themeId(c: Context): Int = sp(c).getInt("theme", 0)
    fun setThemeId(c: Context, id: Int) = sp(c).edit().putInt("theme", id).apply()

    /** "bn" or "en": which typing layout the keyboard opens with. */
    fun lastLang(c: Context): String = sp(c).getString("lang", "bn") ?: "bn"
    fun setLastLang(c: Context, lang: String) = sp(c).edit().putString("lang", lang).apply()

    /** Speech recognition language tag: "bn-BD" or "en-US". */
    fun voiceLang(c: Context): String = sp(c).getString("voice_lang", "bn-BD") ?: "bn-BD"
    fun setVoiceLang(c: Context, tag: String) = sp(c).edit().putString("voice_lang", tag).apply()
}
