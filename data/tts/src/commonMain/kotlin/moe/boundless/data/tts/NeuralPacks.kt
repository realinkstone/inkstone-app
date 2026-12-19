package moe.boundless.data.tts

import moe.boundless.core.model.tts.TtsTier
import moe.boundless.core.model.tts.VoiceId

/** One downloadable group of neural voices: Kokoro (many voices in one model) or a single Piper voice. */
public data class NeuralPack(
    val id: String,
    val engine: String,
    val name: String,
    val description: String,
    val bytes: Long,
    val tier: TtsTier,
    val voices: List<VoiceInfo>,
)

/** Every neural pack the app offers, and how a voice finds its pack and speaker inside it. */
public object NeuralPacks {
    /** The engine id of the single-voice Piper packs. */
    public const val PIPER: String = "piper"

    private class PiperVoice(
        val code: String,
        val name: String,
        val language: String,
        val gender: VoiceGender,
        val high: Boolean,
        val mb: Int,
    )

    // The Piper voices that read a novel well, from the sherpa-onnx catalogue. Each is its own small model that shares one espeak folder.
    private val piper =
        listOf(
            PiperVoice("en_US-ryan-high", "Ryan", "en-US", VoiceGender.Male, true, 121),
            PiperVoice("en_US-lessac-high", "Lessac", "en-US", VoiceGender.Female, true, 109),
            PiperVoice("en_GB-cori-high", "Cori", "en-GB", VoiceGender.Female, true, 109),
            PiperVoice("en_US-amy-medium", "Amy", "en-US", VoiceGender.Female, false, 64),
            PiperVoice("en_US-kristin-medium", "Kristin", "en-US", VoiceGender.Female, false, 64),
            PiperVoice("en_US-norman-medium", "Norman", "en-US", VoiceGender.Male, false, 64),
            PiperVoice("en_US-hfc_female-medium", "HFC Female", "en-US", VoiceGender.Female, false, 64),
            PiperVoice("en_US-hfc_male-medium", "HFC Male", "en-US", VoiceGender.Male, false, 64),
            PiperVoice("en_GB-alba-medium", "Alba", "en-GB", VoiceGender.Female, false, 64),
            PiperVoice("en_GB-northern_english_male-medium", "Northern English", "en-GB", VoiceGender.Male, false, 64),
        )

    /** The engine id of the Pocket TTS pack. */
    public const val POCKET: String = "pocket"

    /** The engine id of the Supertonic pack. */
    public const val SUPERTONIC: String = "supertonic"

    // Pocket speaks in the voice of a short recording. These are English speakers of the VCTK corpus (CC BY 4.0), which Kyutai publishes
    // with the model; the recordings come down one at a time when a voice is first used.
    private val pocketVoices =
        listOf(
            "p225" to VoiceGender.Female,
            "p228" to VoiceGender.Female,
            "p229" to VoiceGender.Female,
            "p233" to VoiceGender.Female,
            "p236" to VoiceGender.Female,
            "p226" to VoiceGender.Male,
            "p227" to VoiceGender.Male,
            "p232" to VoiceGender.Male,
            "p243" to VoiceGender.Male,
            "p258" to VoiceGender.Male,
        )

    private class SupertonicVoice(
        val code: String,
        val trait: String,
        /** The speaker id inside the model's voice file, which the packager merged in file name order: F1 to F5, then M1 to M5. */
        val sid: Int,
    )

    private val supertonicVoices =
        listOf(
            SupertonicVoice("m1", "Upbeat", 5),
            SupertonicVoice("m2", "Deep", 6),
            SupertonicVoice("m3", "Authoritative", 7),
            SupertonicVoice("m4", "Friendly", 8),
            SupertonicVoice("m5", "Warm", 9),
            SupertonicVoice("f1", "Composed", 0),
            SupertonicVoice("f2", "Cheerful", 1),
            SupertonicVoice("f3", "Announcer", 2),
            SupertonicVoice("f4", "Confident", 3),
            SupertonicVoice("f5", "Gentle", 4),
        )

    /** The pack id of Piper voice [code]. */
    public fun piperPackId(code: String): String = "piper-$code"

    /** Every pack, Kokoro first. [installed] says whether a pack's files are on the device. */
    public fun all(installed: (String) -> Boolean): List<NeuralPack> =
        buildList {
            add(
                NeuralPack(
                    id = KokoroVoices.ENGINE_ID,
                    engine = KokoroVoices.ENGINE_ID,
                    name = "Kokoro",
                    description =
                        "The most natural voices here: expressive, with a human reading rhythm. 53 voices across 8 languages " +
                            "(English, Chinese, Spanish, French, Hindi, Italian, Japanese, Portuguese). " +
                            "Works fully offline once downloaded.",
                    bytes = KokoroVoices.DOWNLOAD_BYTES,
                    tier = TtsTier.High,
                    voices = KokoroVoices.voices(installed(KokoroVoices.ENGINE_ID)),
                ),
            )
            add(
                NeuralPack(
                    id = POCKET,
                    engine = POCKET,
                    name = "Pocket TTS (Kyutai)",
                    description =
                        "A small, lifelike English model from Kyutai that reads with a calm, natural rhythm. " +
                            "Voices come from the VCTK corpus. " +
                            "Model and voices are CC BY 4.0: Pocket TTS by Kyutai, voices by the University of Edinburgh.",
                    bytes = 98_336_520L,
                    tier = TtsTier.High,
                    voices =
                        pocketVoices.mapIndexed { index, (code, gender) ->
                            val kind = if (gender == VoiceGender.Female) "Female" else "Male"
                            val number = pocketVoices.take(index + 1).count { it.second == gender }
                            VoiceInfo(
                                id = VoiceId(POCKET, code),
                                displayName = "Pocket $kind $number",
                                language = "en-GB",
                                gender = gender,
                                tier = TtsTier.High,
                                installed = installed(POCKET),
                                downloadBytes = 98_336_520L,
                            )
                        },
                ),
            )
            add(
                NeuralPack(
                    id = SUPERTONIC,
                    engine = SUPERTONIC,
                    name = "Supertonic 3",
                    description =
                        "Very fast and light, with ten speakers (Upbeat, Deep, Authoritative, Friendly, Warm, Composed, Cheerful, " +
                            "Announcer, Confident, Gentle) in 31 languages. " +
                            "Code MIT, model weights OpenRAIL, by Supertone.",
                    bytes = 128_774_318L,
                    tier = TtsTier.Standard,
                    voices =
                        supertonicVoices.map { v ->
                            VoiceInfo(
                                id = VoiceId(SUPERTONIC, v.code),
                                displayName = "${v.code.uppercase()} ${v.trait}",
                                language = "en-US",
                                gender = if (v.code.startsWith("f")) VoiceGender.Female else VoiceGender.Male,
                                tier = TtsTier.Standard,
                                installed = installed(SUPERTONIC),
                                downloadBytes = 128_774_318L,
                            )
                        },
                ),
            )
            for (v in piper) {
                val id = piperPackId(v.code)
                add(
                    NeuralPack(
                        id = id,
                        engine = PIPER,
                        name = "${v.name} (${if (v.high) "High" else "Medium"})",
                        description =
                            "A clear, steady narrator voice, ${v.language}. " +
                                "A compact neural voice that runs quickly on any phone and works offline.",
                        bytes = v.mb * 1_000_000L,
                        tier = TtsTier.Standard,
                        voices =
                            listOf(
                                VoiceInfo(
                                    id = VoiceId(PIPER, v.code),
                                    displayName = "${v.name} (${if (v.high) "High" else "Medium"})",
                                    language = v.language,
                                    gender = v.gender,
                                    tier = TtsTier.Standard,
                                    installed = installed(id),
                                    downloadBytes = v.mb * 1_000_000L,
                                ),
                            ),
                    ),
                )
            }
        }

    /** The pack and speaker id of [voice], or null for a voice that is not a neural one. */
    public fun locate(voice: VoiceId): Pair<String, Int>? =
        when (voice.engine) {
            KokoroVoices.ENGINE_ID -> KokoroVoices.speakerId(voice.name)?.let { KokoroVoices.ENGINE_ID to it }
            PIPER -> piperPackId(voice.name) to 0
            POCKET -> POCKET to 0
            SUPERTONIC -> SUPERTONIC to (supertonicVoices.firstOrNull { it.code == voice.name }?.sid ?: 0)
            else -> null
        }
}
