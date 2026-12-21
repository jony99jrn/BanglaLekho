package com.jrn.shobdo

import android.graphics.Color

/**
 * Colours of the keyboard. The Bangladesh flag is deep green with a red disc,
 * so green is the base and red is the accent (mic, enter, active shift).
 */
class KbTheme(
    val id: Int,
    val name: String,
    val bg: Int,          // keyboard background
    val key: Int,         // letter keys
    val keyText: Int,
    val special: Int,     // shift, delete, page keys
    val specialText: Int,
    val accent: Int,      // mic / enter
    val accentText: Int,
    val pressed: Int,
    val stripText: Int,   // text on the background (top strip, voice panel)
)

object Themes {
    val DESH = KbTheme(
        id = 0, name = "Desh",
        bg = Color.parseColor("#004D3A"),
        key = Color.parseColor("#F6F3E9"),
        keyText = Color.parseColor("#12302A"),
        special = Color.parseColor("#B9D9C7"),
        specialText = Color.parseColor("#0A3B2E"),
        accent = Color.parseColor("#F42A41"),
        accentText = Color.WHITE,
        pressed = Color.parseColor("#FFC9D0"),
        stripText = Color.WHITE,
    )

    val NIGHT = KbTheme(
        id = 1, name = "Night",
        bg = Color.parseColor("#0A1F18"),
        key = Color.parseColor("#1F3D33"),
        keyText = Color.parseColor("#EAF5EF"),
        special = Color.parseColor("#2F5446"),
        specialText = Color.parseColor("#EAF5EF"),
        accent = Color.parseColor("#F42A41"),
        accentText = Color.WHITE,
        pressed = Color.parseColor("#427562"),
        stripText = Color.parseColor("#DDEFE6"),
    )

    val all = listOf(DESH, NIGHT)

    fun byId(id: Int): KbTheme = all.firstOrNull { it.id == id } ?: DESH
}
