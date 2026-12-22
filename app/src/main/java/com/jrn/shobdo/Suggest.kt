package com.jrn.shobdo

/**
 * The suggestions behind the bar above the keys. No Android code in here either.
 *
 * [WordBank] holds a list of common Bangla words (assets/bn_words.txt, one per line,
 * most common first). To teach the keyboard more words, just add lines to that file.
 */
class WordBank(words: List<String>) {
    private val list: List<String> = words.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    private val keys: List<String> = list.map { Phonetic.norm(it) }

    val size: Int get() = list.size

    /** Words that sound the same as [typed] once spelling differences are squashed. */
    fun exact(typed: String): List<String> {
        val k = Phonetic.norm(typed)
        if (k.isEmpty()) return emptyList()
        return list.filterIndexed { i, _ -> keys[i] == k }
    }

    /** Longer words that start like [typed] (fuzzy). */
    fun completions(typed: String, limit: Int): List<String> {
        val k = Phonetic.norm(typed)
        if (k.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (i in list.indices) {
            if (keys[i].length > k.length && keys[i].startsWith(k)) {
                out.add(list[i])
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** Words that start with exactly [prefix] (used when typing with Bijoy or the ক খ keys). */
    fun byPrefix(prefix: String, limit: Int): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (w in list) {
            if (w.length > prefix.length && w.startsWith(prefix)) {
                out.add(w)
                if (out.size >= limit) break
            }
        }
        return out
    }
}

/**
 * What the bar shows while a phonetic word is being typed.
 * [best] is what the space key will commit; [all] is the whole bar, best first.
 */
class PhoneticResult(val direct: String, val best: String, val all: List<String>)

object Suggest {
    const val MAX = 6

    fun forPhonetic(latin: String, bank: WordBank?): PhoneticResult {
        val direct = Phonetic.convert(latin)
        val exact = bank?.exact(direct).orEmpty()
        val best = exact.firstOrNull() ?: direct

        val all = LinkedHashSet<String>()
        all.add(best)
        all.add(direct)
        all.addAll(exact)
        if (bank != null) all.addAll(bank.completions(direct, MAX))
        return PhoneticResult(direct, best, all.take(MAX))
    }

    /** The Bangla letters just before the cursor (the word being typed), or "". */
    fun trailingBanglaToken(before: CharSequence?): String {
        if (before == null) return ""
        var i = before.length
        while (i > 0 && before[i - 1].code in 0x0980..0x09FF) i--
        return before.substring(i)
    }
}
