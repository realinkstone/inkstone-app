package moe.boundless.core.model.tts

/**
 * Laughs, hums and sighs written as sounds ("hehehe", "fufufu", "hmmmm") respelled so a voice says them as sounds and does not read
 * the letters or stumble over them. They are ordinary pronunciation entries, so they sit in the same list as the reader's own and
 * can be switched off with the Vocal sounds switch.
 */
public object VocalSounds {
    private fun rule(
        id: String,
        pattern: String,
        say: String,
    ) = PronunciationEntry(id = "vocal-$id", match = pattern, say = say, kind = MatchKind.Regex, note = "Vocal sound")

    /** The built in sounds, longer runs first so "hehehe" is not taken for "hehe" followed by "he". */
    public val entries: List<PronunciationEntry> =
        listOf(
            rule("ha-long", """(?i)\b(?:ha){3,}\b""", "ha, ha, ha"),
            rule("ha", """(?i)\bhaha\b""", "ha, ha"),
            rule("he-long", """(?i)\b(?:he){3,}\b""", "heh, heh, heh"),
            rule("he", """(?i)\bhehe\b""", "heh, heh"),
            rule("hi-long", """(?i)\b(?:hi){3,}\b""", "hee, hee, hee"),
            rule("hi", """(?i)\bhihi\b""", "hee, hee"),
            rule("ufufu", """(?i)\bufu(?:fu)+\b""", "oo, foo, foo"),
            rule("fu-long", """(?i)\b(?:fu){3,}\b""", "foo, foo, foo"),
            rule("fu", """(?i)\bfufu\b""", "foo, foo"),
            rule("ku-long", """(?i)\b(?:ku){3,}\b""", "koo, koo, koo"),
            rule("ku", """(?i)\bkuku\b""", "koo, koo"),
            rule("muha", """(?i)\bmu(?:ha)+h?\b""", "mwah, ha, ha, ha"),
            rule("ahaha", """(?i)\ba(?:ha){2,}\b""", "ah, ha, ha, ha"),
            rule("hmm", """(?i)\bh+m{2,}\b""", "hmm"),
            rule("hmph", """(?i)\bhm+ph+\b""", "hmph"),
            rule("tsk", """(?i)\btsk(?:[ -]tsk)*\b""", "tisk"),
            rule("pfft", """(?i)\bp+f+t+\b""", "puh"),
            rule("nn", """(?i)\bn{3,}\b""", "mm"),
            // More laughs, in the styles novels borrow from manga and anime.
            rule("kekeke", """(?i)\b(?:ke){3,}\b""", "keh, keh, keh"),
            rule("gehehe", """(?i)\bgehe(?:he)+\b""", "geh, heh, heh"),
            rule("ohoho", """(?i)\b(?:oho){2,}h?o?\b""", "oh, ho, ho, ho"),
            rule("bwahaha", """(?i)\b(?:bwa|wa|kya|nya|gya)(?:ha){2,}h?\b""", "wah, ha, ha, ha"),
            rule("hah-long", """(?i)\bh(?:ah){3,}\b""", "hah, hah, hah"),
            rule("snrk", """(?i)\bsn+(?:rk|ort)+\b""", "snort"),
            // Hums, hesitations and thinking sounds.
            rule("mmm", """(?i)\bm{3,}\b""", "mmm"),
            rule("mhm", """(?i)\bm+h+m+\b""", "mm hm"),
            rule("um", """(?i)\b(?:u+h*m{2,}|u+h{2,})\b""", "um"),
            rule("eh", """(?i)\be+h{2,}\b""", "eh"),
            rule("ehh-long", """(?i)\be{3,}h*\b""", "eh"),
            // Cries, shrieks and surprise.
            rule("kyaa", """(?i)\b(?:ky|gy|ny)a{2,}h*\b""", "kyah"),
            rule("uwaa", """(?i)\bu?wa{2,}h*\b""", "wah"),
            rule("waah", """(?i)\bwa+h{2,}\b""", "wah"),
            rule("aaa", """(?i)\ba{4,}h*\b""", "aah"),
            rule("hic", """(?i)\bhic+\b""", "hick"),
            rule("oho-single", """(?i)\boho\b""", "oh ho"),
            rule("uwu", """(?i)\bu[wv]u\b""", "oo woo"),
            // Tuts, growls and sleep.
            rule("tch", """(?i)\bt+ch+\b""", "tisk"),
            rule("grr", """(?i)\bgr+r{2,}\b""", "grr"),
            rule("zzz", """(?i)\bz{3,}\b""", "zzz"),
            rule("hnn", """(?i)\bh+n+\b""", "hnn"),
        )
}
