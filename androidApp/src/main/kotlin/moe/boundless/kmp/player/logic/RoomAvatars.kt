package moe.boundless.kmp.player.logic

/** How a viewer of a Watch Together room is drawn: a round initial in a steady colour. The same as the Apple players. */
internal object RoomAvatars {
    /** The letters in the circle: two initials of a name with two words, "G3" for "guest3", else the first two letters. */
    fun initials(name: String): String {
        val words = name.split(' ', '_', '.').filter { it.isNotEmpty() }.take(WORDS)
        val letters = words.map { it.first().uppercase() }.joinToString("")
        if (letters.isNotEmpty() && words.size > 1) return letters
        // A guest is "guest3": G3 reads better than G.
        if (name.startsWith("guest")) name.drop(GUEST.length).toIntOrNull()?.let { return "G$it" }
        return name.take(LETTERS).uppercase()
    }

    /** The place of [name]'s colour among [count] colours, the same for the same name every time. */
    fun toneIndex(
        name: String,
        count: Int,
    ): Int {
        var sum = 0
        for (char in name) sum = (sum * SPREAD + char.code) and MASK
        return sum % count
    }

    private const val WORDS = 2
    private const val LETTERS = 2
    private const val GUEST = "guest"
    private const val SPREAD = 31
    private const val MASK = 0xFFFF
}
