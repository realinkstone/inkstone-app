package moe.boundless.core.model.tts

/**
 * Turns a name written in pinyin into a respelling an English voice says about right, so `Duge` becomes `Doo-guh` and `Zhang Wei`
 * `Jahng Way`. It is a starting point the reader edits in the dictionary, not a promise: pinyin has sounds English has no letters
 * for, and a name that is not pinyin comes back null.
 */
public object PinyinRespeller {
    private val initialSounds =
        mapOf(
            "b" to "b",
            "p" to "p",
            "m" to "m",
            "f" to "f",
            "d" to "d",
            "t" to "t",
            "n" to "n",
            "l" to "l",
            "g" to "g",
            "k" to "k",
            "h" to "h",
            "j" to "j",
            "q" to "ch",
            "x" to "sh",
            "zh" to "j",
            "ch" to "ch",
            "sh" to "sh",
            "r" to "r",
            "z" to "dz",
            "c" to "ts",
            "s" to "s",
        )
    private val initialsLongestFirst =
        listOf("zh", "ch", "sh") + listOf("b", "p", "m", "f", "d", "t", "n", "l", "g", "k", "h", "j", "q", "x", "r", "z", "c", "s")

    // Finals as typed (v is the u with two dots), with the sound each makes after an ordinary initial.
    private val finalSounds =
        mapOf(
            "a" to "ah",
            "o" to "woh",
            "e" to "uh",
            "ai" to "eye",
            "ei" to "ay",
            "ao" to "ow",
            "ou" to "oh",
            "an" to "ahn",
            "en" to "un",
            "ang" to "ahng",
            "eng" to "ung",
            "ong" to "oong",
            "er" to "ar",
            "i" to "ee",
            "ia" to "yah",
            "ie" to "yeh",
            "iao" to "yow",
            "iu" to "yoh",
            "ian" to "yen",
            "in" to "een",
            "iang" to "yahng",
            "ing" to "eeng",
            "iong" to "yoong",
            "u" to "oo",
            "ua" to "wah",
            "uo" to "woh",
            "uai" to "wye",
            "ui" to "way",
            "uan" to "wahn",
            "un" to "wun",
            "uang" to "wahng",
            "ueng" to "wung",
            "v" to "ew",
            "ve" to "yweh",
            "van" to "ywen",
            "vn" to "yewn",
        )
    private val finalsLongestFirst = (finalSounds.keys + "ue").sortedByDescending { it.length }
    private val frontInitials = setOf("j", "q", "x")

    // Whole syllables that start with y or w, which pinyin writes differently from the rest.
    private val yw =
        mapOf(
            "yi" to "ee",
            "ya" to "yah",
            "ye" to "yeh",
            "yao" to "yow",
            "you" to "yoh",
            "yan" to "yen",
            "yin" to "een",
            "yang" to "yahng",
            "ying" to "eeng",
            "yong" to "yoong",
            "yu" to "yew",
            "yue" to "yweh",
            "yuan" to "ywen",
            "yun" to "yewn",
            "yo" to "yoh",
            "wu" to "oo",
            "wa" to "wah",
            "wo" to "woh",
            "wai" to "wye",
            "wei" to "way",
            "wan" to "wahn",
            "wen" to "wun",
            "wang" to "wahng",
            "weng" to "wung",
        )

    /** The respelling of [name] (one or more pinyin words separated by spaces), or null when it is not pinyin. */
    public fun suggest(name: String): String? {
        val words = name.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val out = ArrayList<String>()
        for (word in words) {
            if (!word.all { it.isLetter() || it == '\'' }) return null
            val syllables = parse(word.lowercase().replace("ü", "v").replace("'", ""), 0) ?: return null
            val joined = syllables.joinToString("-")
            out += if (word.first().isUpperCase()) joined.replaceFirstChar { it.uppercase() } else joined
        }
        return out.joinToString(" ")
    }

    // Splits a word into syllables, trying the longest final first and backing up when the rest cannot be read.
    private fun parse(
        word: String,
        at: Int,
    ): List<String>? {
        if (at == word.length) return emptyList()
        for (length in word.length - at downTo 1) {
            val whole = yw[word.substring(at, at + length)]
            if (whole != null) {
                val rest = parse(word, at + length)
                if (rest != null) return listOf(whole) + rest
            }
        }
        val initialOptions = initialsLongestFirst.filter { word.startsWith(it, at) } + ""
        for (initial in initialOptions) {
            val afterInitial = at + initial.length
            for (final in finalsLongestFirst) {
                if (!word.startsWith(final, afterInitial)) continue
                val effective = effectiveFinal(initial, final)
                val sound = finalSounds[effective] ?: continue
                val rest = parse(word, afterInitial + final.length) ?: continue
                return listOf(syllable(initial, effective, sound)) + rest
            }
        }
        return null
    }

    // After j, q and x the written u is the u with two dots; ue is that sound with e.
    private fun effectiveFinal(
        initial: String,
        final: String,
    ): String =
        when {
            final == "ue" -> "ve"
            initial in frontInitials && (final == "u" || final == "uan" || final == "un") -> "v" + final.drop(1)
            else -> final
        }

    private fun syllable(
        initial: String,
        final: String,
        sound: String,
    ): String {
        val start = initialSounds[initial].orEmpty()
        val body =
            when {
                final == "i" && initial in setOf("zh", "ch", "sh", "r") -> "ur"
                final == "i" && initial in setOf("z", "c", "s") -> "uh"
                else -> sound
            }
        return start + body
    }
}
