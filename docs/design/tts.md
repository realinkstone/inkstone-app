# Text to speech

Read-aloud for novels, as human as possible, fully offline, with every control a listener could want. Proposal, 2026-11-02, for 3.5.0.
Nothing here is built. Samples of the engines are in `~/Desktop/Boundless-TTS-samples`.

## 1. Tiers

The reader picks a tier per title or globally; the app groups voices by tier.

| Tier | Engine | Download | Notes |
| --- | --- | --- | --- |
| Basic | The phone's own voices (AVSpeechSynthesizer, Android TextToSpeech) | none | Always there, any language the system has. |
| Standard | Supertonic 3 (MIT code; check the weights' terms) | about 120 MB | About 9 times realtime on a laptop CPU, 31 languages, 10 voices, 44 kHz. The one that must run well on older phones. |
| High | Kokoro 82M int8 (Apache 2.0) | about 126 MB | 54 voices in en, zh, es, fr, hi, it, ja, pt. More depth and expression; about 1.4 times realtime on a laptop CPU, so sentence streaming is required. |
| Studio, later | A large cloning model (Chatterbox or Orpheus class) | 1 to 3 GB | Needs a GPU: Mac, Windows and the newest phones only. Voice cloning from the reader's own recording. Not sampled yet. |

Pocket TTS sounded good in the samples but its weights are non commercial, so it is not a candidate. espeak-ng is GPL and is avoided: both
Kokoro and Supertonic run from lexicons without it. Models are downloaded on demand and never bundled (the app ships empty, see the
Inkstone rule), listed in a Voices page with size, language and a play sample.

## 2. Architecture

- `core/model/tts`: `TtsSettings`, `VoiceId`, `PronunciationRule`, the shaping parameters, the sentence splitter.
- `data/tts`: `TtsEngine` interface (`synthesize(sentence, voice, params): Pcm`), the engine adapters (system, sherpa-onnx Supertonic,
  sherpa-onnx Kokoro), `VoiceCatalog` (what is installed, what can be downloaded), `AudioCache` (rendered chapters on disk).
- `feature/reader` novel reader: the listen controller. Plays sentence by sentence: the next two sentences are synthesized while the
  current one plays, so a slow engine still sounds continuous. The speed of each engine is measured on first use and decides the
  buffer depth and whether to warn that a voice is too slow for this phone.
- Platform: Android a foreground media service with a MediaSession; Apple an AVAudioSession playback category with Now Playing and
  remote commands. sherpa-onnx has Kotlin, Swift and C APIs, so one runtime serves Android, iOS, Mac and Windows.
- Shaping (section 3) is plain DSP on the PCM after synthesis, so it works for every engine and costs almost nothing.

## 3. Voice shaping, including gravitas

All of these apply on top of any voice and are saved per voice, per title or globally.

| Control | Range | What it does |
| --- | --- | --- |
| Depth (pitch and formants) | -6 to +6 semitones | Lowers pitch and formants together, which makes the speaker sound larger. This is the main gravitas control. |
| Pitch only | later | Moves pitch without the body of the voice; needs a formant preserving shifter (PSOLA), so the first build has Depth only. |
| Warmth | -6 to +9 dB, low shelf at 110 Hz | Chest resonance. |
| Brightness | -6 to +6 dB, high shelf at 6 kHz | Air and clarity. |
| Presence | -4 to +4 dB, around 3 kHz | Consonant clarity at low volume. |
| Dynamics | Off, light, medium, strong | A compressor that evens quiet and loud words; strong gives a broadcast sound. |
| Room | 0 to 100 percent | A short reverb or echo for a hall or narrator booth feel. |
| Speed | 0.5 to 3 times, with pitch kept | The engine's own rate where it has one, else time stretch. |
| Pace variance | 0 to 100 percent | Small natural changes in speed from sentence to sentence so it does not sound metronomic. |

Presets built from these: Natural (all off), Gravitas Subtle (depth -1, warmth +3), Gravitas Deep (depth -2, warmth +5, dynamics
medium, speed 0.95), Gravitas Epic (depth -3, warmth +6, room 20 percent, speed 0.9), Audiobook, Bedtime (slow, soft, low
brightness), Podcast. The reader can save their own presets. Sample files `4-gravitas-*.wav` show the idea with ffmpeg filters.

Engine native controls that exist and are exposed where the engine has them: Kokoro voice blending (mix two voices by a percent to
make a voice of one's own), Kokoro and Supertonic diffusion steps (quality against speed), Supertonic language.

## 4. Everything else the reader can set

Voice
- Tier, engine and voice, with a play sample, favourites and a recently used row.
- A separate voice for quoted dialogue and for narration, and optionally a second dialogue voice for a second speaker where the text
  makes it clear. Per title voices.
- Voice blending, and in Studio voice cloning from the reader's own recording (their own voice only).

Speech
- Pause lengths: after a comma, a sentence, a paragraph, a scene break, a chapter title (each 0 to 2 seconds).
- How to read: numbers, dates, abbreviations and units; ellipses and dashes as pauses; sound effects and emphasis marks as spoken,
  softened or skipped; character names spelled the way the reader wants.
- Language: automatic by paragraph, with a voice mapped to each language.

Text rules
- Skip: author notes, translator notes, chapter headings, footnotes, links, watermarks and site banners, anything in brackets or
  asterisks, repeated title lines. Each is a switch plus a custom pattern.
- Pronunciation dictionary: a word, its respelling or phonemes, per title or global. It reuses the Text Replacement rules the novel
  reader already has, so a replacement can be marked "for speech only".

Playback
- Play from the top, from where the reader is, or from a tapped sentence. Skip a sentence or a paragraph, back or forward, with
  the volume keys, headset buttons and a lock screen player.
- The reader highlights the sentence being read and follows it, or stays where it is.
- Auto advance to the next chapter, with an optional short chime or a chapter announcement.
- Sleep timer: minutes, end of chapter, end of the title, or "after this paragraph"; it fades out.
- Audio ducking or pausing for calls and other apps, resume after a call, continue on Bluetooth and in the car.
- Position is saved with the reading position, so reading and listening continue from each other.

Offline and storage
- Voice manager: size, languages, delete, update, and a storage total.
- Render a chapter, a range or a whole title to audio ahead of time, in the background and while charging, so playback starts
  at once and uses no battery for synthesis. Export a chapter or a title as an audio file (m4a or mp3) through Artifact.
- Battery saver: switch to a lighter voice below a battery level, or when low power mode is on.
- Cache size limit with least recently used cleanup, like the chapter cache.

## 5. Data and sync

Settings are device settings kept like the other reader settings and included in Backup. Pronunciation rules and presets sync with
the account like Text Replacement. Rendered audio never syncs.

Listening time is local only at first. Whether it counts toward streaks, weekly goals and the clan boards needs a decision, because
those are computed on the server from reading progress and a listening claim would come from the app (see the streak lockdown). The
safe option is that listening counts when it advances the reading position through the same server path as reading.

## 6. Order of work

1. The engine interface, the system voices adapter, the listen controller, sentence streaming, the lock screen player, the sleep timer and the highlight.
2. Supertonic and Kokoro through sherpa-onnx on Android and Apple, the Voices page and downloads, speed measurement.
3. Shaping DSP, presets, text rules, the pronunciation dictionary and the dialogue and narration voices.
4. Pre rendering and audio export, battery saver, voice blending.
5. Studio tier and cloning, after measuring what the phones can do.

## 7. Open decisions

- Whether listening counts toward streaks and goals (section 5).
- The hosting and size policy for voice downloads, and whether Kokoro ships for every language or only English first.
- Whether comics are ever in scope (it would need text recognition on pages) or this is novels only.
- The supertonic weights licence, to be read before shipping.

## 8. Built so far

In `core/model/tts` (pure Kotlin, tested on the JVM): the models (`TtsTier`, `VoiceId`, `VoiceShaping`, presets, pauses, skip rules,
`TtsSettings`), `SentenceSplitter` (sentences, dialogue against narration, headings, scene breaks), `SpeechTextPrep` (skip rules),
`ShapingDsp` (pitch and formant shift, WSOLA time stretch, shelves and peak, compressor, room, limiter) and `ListenTiming` with the
sleep timer.

Pronunciation (`core/model/tts` and `core/preferences`): `PronunciationEntry` (a word, phrase or regex, with a respelling and
optional IPA, global, per source or per title), `PronunciationEngine` (one pass, longest match, a title beats a source beats the
general entry, Chinese Japanese and Korean text matched without spaces, IPA spans for engines that take phonemes, hyphen styles for
engines that read a hyphen as a pause), `PinyinRespeller` (`Duge` to `Doo-guh`), `NameSuggestions` (names that repeat in a chapter),
`PronunciationBulk` (`duge = doo-guh | ipa` lines to paste or share), and the stored dictionary (`PronunciationDictionary` over the
DataStore as JSON). The backup blob and the sync with the account for it are not wired yet.

`data/tts`: the engine contracts (`PcmEngine`, `DirectEngine`, `PcmPlayer`, `VoiceInfo`) and `ListenController`, which reads a chapter
a sentence at a time, makes the next sentences ahead by the engine's measured speed, applies the dictionary and the shaping, picks the
dialogue or narration voice, pauses by the break, supports pause, skip by sentence or paragraph, seek, a changed setting, the sleep
timer with a fade, and reports engine errors. 12 tests with fake engines under virtual time.

Not built: the system voice engines (AVSpeechSynthesizer, Android TextToSpeech), the sherpa-onnx engines and the PCM players, the
Voices page and downloads, the reader controls and the lock screen player, the dictionary editor pages, and the backup and account
sync of the dictionary.
