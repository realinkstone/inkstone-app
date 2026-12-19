package moe.boundless.core.model.translation

/**
 * Comic lettering is set in capitals, and translation models read capitals badly: they treat a shouted word as a name or a different
 * word, so "BIEN SÛR" comes back as "Good SÜR". Text that is all capitals is put in sentence case before it is translated; anything with
 * real mixed case is left as it is.
 */
public object TextCase {
    private const val MIN_LETTERS = 4
    private const val LOWER_SHARE = 0.1
    private val pronoun = Regex("\\bi\\b(?=$|[\\s'’,.!?])")

    /** [text] in sentence case when it is shouted, else as it is. [language] 'en' also keeps the pronoun in capitals. */
    public fun calmShouting(
        text: String,
        language: String? = null,
    ): String {
        var upper = 0
        var lower = 0
        for (c in text) {
            val s = c.toString()
            if (s != s.lowercase()) {
                upper++
            } else if (s != s.uppercase()) {
                lower++
            }
        }
        val letters = upper + lower
        // A short run of capitals (an initialism, a sound effect) is not shouting, and a line with a good share of lower case is already
        // written normally.
        if (letters < MIN_LETTERS || upper == 0 || lower > letters * LOWER_SHARE) return text
        val out = StringBuilder()
        var startOfSentence = true
        for (c in text) {
            val s = c.toString()
            val isLetter = s != s.lowercase() || s != s.uppercase()
            if (isLetter) {
                out.append(if (startOfSentence) s.uppercase() else s.lowercase())
                startOfSentence = false
            } else {
                out.append(c)
                if (c == '.' || c == '!' || c == '?' || c == '…') startOfSentence = true
            }
        }
        val calmed = out.toString()
        // English writes the pronoun in capitals whatever the sentence does.
        return if (language == "en") calmed.replace(pronoun, "I") else calmed
    }
}
