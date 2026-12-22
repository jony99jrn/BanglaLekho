package com.jrn.shobdo

/**
 * Phonetic Bangla typing (Avro style): type English letters, get Bangla.
 *   ami -> আমি     bangla -> বাংলা     prem -> প্রেম
 *
 * This file has NO Android code on purpose, so it is easy to read and to test.
 *
 * Rules in short (letters are case-sensitive, like Avro):
 *   - the longest matching piece wins:  "kh" is খ, not ক + হ
 *   - capitals are the "heavy" sounds:  t = ত, T = ট,  d = দ, D = ড,  n = ন, N = ণ
 *   - "o" after a consonant is silent (kol -> কল);  "O" gives the ো sign (kO -> কো)
 *   - r / y / w right after a consonant make a conjunct:  pr -> প্র,  by -> ব্য,  sw -> স্ব
 *   - the same consonant twice makes a conjunct:  tt -> ত্ত,  dd -> দ্দ
 *   - "rr" before a consonant is the reph:  korrmo -> কর্ম
 */
object Phonetic {
    const val HAS = "\u09CD"          // ্  hasanta (joins consonants)
    private const val NUKTA = "\u09BC" // ়

    private class Vowel(val independent: String, val sign: String)

    // vowels: stand-alone form (word start / after a vowel) and sign form (after a consonant)
    private val vowels: Map<String, Vowel> = mapOf(
        "o" to Vowel("অ", ""),            // silent after a consonant
        "a" to Vowel("আ", "\u09BE"),
        "aa" to Vowel("আ", "\u09BE"),
        "i" to Vowel("ই", "\u09BF"),
        "I" to Vowel("ঈ", "\u09C0"),
        "ii" to Vowel("ঈ", "\u09C0"),
        "ee" to Vowel("ঈ", "\u09C0"),
        "u" to Vowel("উ", "\u09C1"),
        "oo" to Vowel("উ", "\u09C1"),
        "U" to Vowel("ঊ", "\u09C2"),
        "uu" to Vowel("ঊ", "\u09C2"),
        "rri" to Vowel("ঋ", "\u09C3"),
        "e" to Vowel("এ", "\u09C7"),
        "oi" to Vowel("ঐ", "\u09C8"),
        "OI" to Vowel("ঐ", "\u09C8"),
        "O" to Vowel("ও", "\u09CB"),
        "ou" to Vowel("ঔ", "\u09CC"),
        "OU" to Vowel("ঔ", "\u09CC"),
    )

    private val consonants: Map<String, String> = mapOf(
        "k" to "ক", "kh" to "খ", "g" to "গ", "gh" to "ঘ", "Ng" to "ঙ",
        "c" to "চ", "ch" to "চ", "chh" to "ছ", "j" to "জ", "jh" to "ঝ", "NG" to "ঞ",
        "T" to "ট", "Th" to "ঠ", "D" to "ড", "Dh" to "ঢ", "N" to "ণ",
        "t" to "ত", "th" to "থ", "d" to "দ", "dh" to "ধ", "n" to "ন",
        "p" to "প", "ph" to "ফ", "f" to "ফ", "b" to "ব", "bh" to "ভ", "v" to "ভ", "m" to "ম",
        "z" to "য", "l" to "ল", "sh" to "শ", "S" to "শ", "Sh" to "ষ", "s" to "স", "h" to "হ",
        "R" to "ড" + NUKTA, "Rh" to "ঢ" + NUKTA,   // ড় ঢ়
        "q" to "ক", "Y" to "য" + NUKTA,             // য়
        "x" to "ক" + HAS + "স",
        // common conjuncts typed in one go
        "kkh" to "ক" + HAS + "ষ", "ksh" to "ক" + HAS + "ষ",
        "GN" to "জ" + HAS + "ঞ", "gg" to "জ" + HAS + "ঞ",
        "ngk" to "ঙ" + HAS + "ক", "ngkh" to "ঙ" + HAS + "খ",
        "ngg" to "ঙ" + HAS + "গ", "nggh" to "ঙ" + HAS + "ঘ",
        "ddh" to "দ" + HAS + "ধ", "tth" to "ত" + HAS + "থ",
        "cch" to "চ" + HAS + "ছ", "cchh" to "চ" + HAS + "ছ",
    )

    /** Letters that become a conjunct when typed twice (tt -> ত্ত). */
    private val doublable = setOf("k", "c", "j", "T", "D", "t", "d", "p", "b", "m", "l", "n", "N", "s", "z")

    private const val CONSONANT_LETTERS = "bcdfghjklmnpqrstvxyzBCDFGHJKLMNPQRSTVXYZw"

    /** English letters -> Bangla text. A capital with no meaning of its own ("K") is read as lower case. */
    fun convert(text: String): String {
        val src = StringBuilder(text)
        val out = StringBuilder()
        var afterCons = false        // the last thing written was a consonant (no vowel yet)
        var lastKey: String? = null  // latin key of that consonant, for "tt" -> ত্ত
        var i = 0
        while (i < src.length) {
            var key = matchAt(src, i)
            if (key == null && src[i].isUpperCase()) {
                src.setCharAt(i, src[i].lowercaseChar())
                key = matchAt(src, i)
            }
            if (key == null) {                    // not a Bangla sound: keep the character
                out.append(src[i]); afterCons = false; lastKey = null; i++
                continue
            }
            i += key.length

            when {
                key == "ng" -> { out.append("ং"); afterCons = false; lastKey = null }

                key == "rr" -> {
                    val next = if (i < src.length) src[i] else ' '
                    out.append("র").append(HAS)
                    if (next !in CONSONANT_LETTERS) out.append("র")
                    afterCons = false; lastKey = null
                }

                key == "y" -> {
                    if (afterCons) out.append(HAS).append("য") else out.append("য").append(NUKTA)
                    afterCons = true; lastKey = null
                }

                key == "r" -> {
                    if (afterCons) out.append(HAS)
                    out.append("র")
                    afterCons = true; lastKey = null
                }

                key == "w" -> {
                    if (afterCons) { out.append(HAS).append("ব"); afterCons = true }
                    else { out.append("ও"); afterCons = false }
                    lastKey = null
                }

                vowels.containsKey(key) -> {
                    val v = vowels.getValue(key)
                    if (afterCons) {
                        out.append(v.sign)
                        afterCons = false
                    } else {
                        out.append(v.independent)
                    }
                    lastKey = null
                }

                else -> {
                    val b = consonants.getValue(key)
                    if (afterCons && lastKey == key && key in doublable) out.append(HAS)
                    out.append(b)
                    afterCons = true
                    lastKey = key
                }
            }
        }
        return out.toString()
    }

    /** Longest sound that starts at [pos], or null. */
    private fun matchAt(s: CharSequence, pos: Int): String? {
        var n = minOf(4, s.length - pos)
        while (n >= 1) {
            val piece = s.subSequence(pos, pos + n).toString()
            if (isSound(piece)) return piece
            n--
        }
        return null
    }

    private fun isSound(k: String) =
        k == "ng" || k == "rr" || k == "y" || k == "r" || k == "w" ||
            vowels.containsKey(k) || consonants.containsKey(k)

    // ------------------------------------------------------------------ fuzzy form for the word list

    /**
     * Squashes spelling differences that are hard to type phonetically, so that
     * "tomake" (typed তমাকে) can find the dictionary word তোমাকে:
     * hasanta, ো and ্য are dropped, doubled consonants become one (ধন্নবাদ ~ ধন্যবাদ),
     * ী/ূ/ঈ/ঊ become short, শ ষ স become one, and so on.
     */
    fun norm(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            // ্য (ya-phola) is dropped completely: ধন্যবাদ ~ ধনবাদ
            if (ch == '\u09CD' && i + 1 < s.length && s[i + 1] == 'য') { i += 2; continue }
            val mapped: String? = when (ch) {
                '\u09CD', '\u09CB', '\u09BC' -> ""      // ্  ো  ়  dropped
                '\u09C0' -> "\u09BF"                    // ী -> ি
                '\u09C2' -> "\u09C1"                    // ূ -> ু
                'ঈ' -> "ই"
                'ঊ' -> "উ"
                'ষ', 'স' -> "শ"
                'ণ' -> "ন"
                'ছ' -> "চ"
                'য' -> "জ"
                'ৎ' -> "ত"
                '\u09C3', 'ঋ' -> "রি"                    // ৃ -> রি
                else -> null
            }
            val add = mapped ?: ch.toString()
            for (c in add) {
                // doubled consonant letters count once
                val isCons = c.code in 0x0995..0x09B9
                if (isCons && sb.isNotEmpty() && sb[sb.length - 1] == c) continue
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
