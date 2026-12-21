package com.jrn.shobdo

/** The "pages" of the keyboard. */
enum class Page { EN, BN1, BN2, SYM1, SYM2 }

enum class Shift { OFF, ON, LOCK }

/** What a key does when pressed. */
enum class KT { CHAR, SHIFT, DEL, ENTER, SPACE, MIC, LANG, PAGE, BACKTEXT, SPACER }

/**
 * One key.
 * label = what is drawn, out = what is typed, w = relative width,
 * page = target page for PAGE keys, small = smaller text.
 */
data class Key(
    val label: String,
    val out: String = label,
    val w: Float = 1f,
    val type: KT = KT.CHAR,
    val page: Page? = null,
    val small: Boolean = false,
)

object Layouts {
    private const val DOT = "\u25CC"          // dotted circle, shown under combining marks
    private const val HASANTA = "\u09CD"      // ্  (joins consonants: ক + ্ + ষ = ক্ষ)
    private const val NUKTA = "\u09BC"        // ়
    private const val CHANDRABINDU = "\u0981" // ঁ

    // ড় ঢ় য় typed as base letter + nukta, the way real Bangla keyboards do it
    private const val DDA = "\u09A1\u09BC"
    private const val DDHA = "\u09A2\u09BC"
    private const val YYA = "\u09AF\u09BC"

    private fun keys(s: String, small: Boolean = false): List<Key> =
        s.trim().split(Regex("\\s+")).map { Key(it, small = small) }

    /** A combining mark drawn on a dotted circle so it is visible alone (া ি ী ...). */
    private fun mark(c: String) = Key(DOT + c, c)

    private fun spacer(w: Float) = Key("", w = w, type = KT.SPACER)
    private fun del() = Key("", w = 1.5f, type = KT.DEL)
    private fun pageKey(label: String, p: Page) =
        Key(label, w = 1.5f, type = KT.PAGE, page = p, small = true)

    fun rows(page: Page, lastText: Page): List<List<Key>> = when (page) {

        Page.EN -> listOf(
            keys("1 2 3 4 5 6 7 8 9 0", small = true),
            keys("q w e r t y u i o p"),
            listOf(spacer(0.5f)) + keys("a s d f g h j k l") + listOf(spacer(0.5f)),
            listOf(Key("", w = 1.5f, type = KT.SHIFT)) + keys("z x c v b n m") + listOf(del()),
            bottom(page, lastText),
        )

        // Bangla page 1: consonants (ব্যঞ্জনবর্ণ)
        Page.BN1 -> listOf(
            keys("ক খ গ ঘ ঙ চ ছ জ ঝ ঞ"),
            keys("ট ঠ ড ঢ ণ ত থ দ ধ ন"),
            keys("প ফ ব ভ ম য র ল শ ষ"),
            listOf(pageKey("স্বর", Page.BN2)) +
                keys("স হ") +
                listOf(Key(DDA), Key(DDHA), Key(YYA), Key("ং"), Key(DOT + HASANTA, HASANTA)) +
                listOf(del()),
            bottom(page, lastText),
        )

        // Bangla page 2: vowels (স্বরবর্ণ), vowel signs (কার) and marks
        Page.BN2 -> listOf(
            keys("অ আ ই ঈ উ ঊ ঋ এ ঐ ও"),
            listOf(
                mark("\u09BE"), mark("\u09BF"), mark("\u09C0"), mark("\u09C1"), mark("\u09C2"),
                mark("\u09C3"), mark("\u09C7"), mark("\u09C8"), mark("\u09CB"), mark("\u09CC"),
            ),
            listOf(Key("ঔ"), Key("ৎ"), Key("ঃ"), Key(DOT + CHANDRABINDU, CHANDRABINDU), Key("ং"),
                Key(DOT + NUKTA, NUKTA), Key("।"), Key(","), Key("."), Key("?")),
            listOf(pageKey("ক খ", Page.BN1)) +
                listOf(Key(DOT + HASANTA, HASANTA), Key("৳"), Key("!"), Key("-"), Key(":"), Key("\""), Key("'")) +
                listOf(del()),
            bottom(page, lastText),
        )

        Page.SYM1 -> listOf(
            keys("1 2 3 4 5 6 7 8 9 0", small = true),
            keys("০ ১ ২ ৩ ৪ ৫ ৬ ৭ ৮ ৯"),
            keys("@ # ৳ \$ % & - + ( )"),
            listOf(pageKey("=\\<", Page.SYM2)) + keys("* \" ' : ; ! ?") + listOf(del()),
            bottom(page, lastText),
        )

        Page.SYM2 -> listOf(
            keys("[ ] { } # % ^ * + ="),
            keys("_ \\ | ~ < > € £ ¥ ₹"),
            keys("` ' \" ; : ! ? / … °"),
            listOf(pageKey("১২৩", Page.SYM1)) + keys("© ® ™ • § ¶ ±") + listOf(del()),
            bottom(page, lastText),
        )
    }

    private fun bottom(p: Page, lastText: Page): List<Key> {
        val sym = p == Page.SYM1 || p == Page.SYM2
        val bn = p == Page.BN1 || p == Page.BN2
        val textIsBn = if (sym) lastText != Page.EN else bn

        val first = when {
            sym -> Key(if (lastText == Page.EN) "ABC" else "কখ", w = 1.4f, type = KT.BACKTEXT, small = true)
            bn -> Key("১২৩", w = 1.4f, type = KT.PAGE, page = Page.SYM1, small = true)
            else -> Key("?123", w = 1.4f, type = KT.PAGE, page = Page.SYM1, small = true)
        }
        val lang = Key(if (textIsBn) "EN" else "বা", w = 1.1f, type = KT.LANG, small = true)
        val mic = Key("", w = 1.1f, type = KT.MIC)
        val comma = Key(",")
        val spaceLabel = when {
            sym -> ""
            bn -> "বাংলা"
            else -> "English"
        }
        val space = Key(spaceLabel, " ", w = 3f, type = KT.SPACE)
        val dot = if (bn) Key("।") else Key(".")
        val enter = Key("", "\n", w = 1.4f, type = KT.ENTER)
        return listOf(first, lang, mic, comma, space, dot, enter)
    }
}
