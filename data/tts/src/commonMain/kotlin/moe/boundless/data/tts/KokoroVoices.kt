package moe.boundless.data.tts

import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId

/** The voices of Kokoro multi-lang v1.0 in the order of its speaker ids. The voice code starts with the language and gender letters. */
public object KokoroVoices {
    /** The engine id in a [VoiceId]. */
    public const val ENGINE_ID: String = "kokoro"

    /** Rough size of the files a reader downloads for Kokoro: the int8 model and the voice file. */
    public const val DOWNLOAD_BYTES: Long = 143_000_000L

    private val codes =
        listOf(
            "af_alloy",
            "af_aoede",
            "af_bella",
            "af_heart",
            "af_jessica",
            "af_kore",
            "af_nicole",
            "af_nova",
            "af_river",
            "af_sarah",
            "af_sky",
            "am_adam",
            "am_echo",
            "am_eric",
            "am_fenrir",
            "am_liam",
            "am_michael",
            "am_onyx",
            "am_puck",
            "am_santa",
            "bf_alice",
            "bf_emma",
            "bf_isabella",
            "bf_lily",
            "bm_daniel",
            "bm_fable",
            "bm_george",
            "bm_lewis",
            "ef_dora",
            "em_alex",
            "ff_siwis",
            "hf_alpha",
            "hf_beta",
            "hm_omega",
            "hm_psi",
            "if_sara",
            "im_nicola",
            "jf_alpha",
            "jf_gongitsune",
            "jf_nezumi",
            "jf_tebukuro",
            "jm_kumo",
            "pf_dora",
            "pm_alex",
            "pm_santa",
            "zf_xiaobei",
            "zf_xiaoni",
            "zf_xiaoxiao",
            "zf_xiaoyi",
            "zm_yunjian",
            "zm_yunxi",
            "zm_yunxia",
            "zm_yunyang",
        )

    /** The speaker id of a voice [name] (`af_heart`), or null for a name Kokoro does not have. */
    public fun speakerId(name: String): Int? = codes.indexOf(name).takeIf { it >= 0 }

    /** Every Kokoro voice as a [VoiceInfo], [installed] when the files are on the device. English voices come first. */
    public fun voices(installed: Boolean): List<VoiceInfo> =
        codes
            .map { code ->
                VoiceInfo(
                    id = VoiceId(ENGINE_ID, code),
                    displayName = displayName(code),
                    language = language(code),
                    gender = if (code[1] == 'f') VoiceGender.Female else VoiceGender.Male,
                    tier = TtsTier.High,
                    installed = installed,
                    downloadBytes = DOWNLOAD_BYTES,
                )
            }.sortedBy { if (it.language.startsWith("en")) 0 else 1 }

    private fun displayName(code: String): String = code.substringAfter('_').replaceFirstChar { it.uppercase() } + " (High)"

    private fun language(code: String): String =
        when (code[0]) {
            'a' -> "en-US"
            'b' -> "en-GB"
            'e' -> "es-ES"
            'f' -> "fr-FR"
            'h' -> "hi-IN"
            'i' -> "it-IT"
            'j' -> "ja-JP"
            'p' -> "pt-BR"
            else -> "zh-CN"
        }
}
