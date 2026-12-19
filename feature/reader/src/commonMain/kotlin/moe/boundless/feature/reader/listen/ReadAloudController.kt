package moe.boundless.feature.reader.listen

import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.tts.SleepTimer
import moe.boundless.core.model.tts.TtsTier
import moe.boundless.data.tts.ListenStatus
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession
import moe.boundless.feature.reader.session.StepCause
import kotlin.time.Clock

/**
 * Read Aloud for the open novel: the button starts the chapter from where the reader is, and the voice goes on to the next chapter by
 * itself when the reader has Auto Advance on. Closing the reader stops the voice.
 */
internal class ReadAloudController(
    private val host: ReaderHost,
) : ReaderController {
    private val service get() = host.services.readAloud
    private var watching = false
    private var continuing = false
    private var replaces = false
    private var advancing = false

    override suspend fun handle(event: ReaderEvent): Boolean {
        val s = service ?: return false
        if (host.current.kind != ReaderKind.Novel) return false
        return when (event) {
            // The auto scroll button reads aloud when the reader chose so.
            ReaderEvent.ToggleAutoScroll -> {
                if (replaces) handle(ReaderEvent.ToggleReadAloud) else false
            }

            is ReaderEvent.RunFloating -> {
                if (replaces && event.button == ReaderFloatingButton.AutoScroll) handle(ReaderEvent.ToggleReadAloud) else false
            }

            is ReaderEvent.SetReadAloudVoice -> {
                val voice =
                    moe.boundless.core.model.tts.VoiceId
                        .parse(event.key)
                s.update { if (event.dialogue) it.copy(dialogueVoice = voice) else it.copy(narrationVoice = voice) }
                restartFromHere(s)
                true
            }

            is ReaderEvent.SetReadAloudSleep -> {
                val timer =
                    when {
                        event.endOfChapter -> {
                            SleepTimer.EndOfChapter
                        }

                        event.minutes > 0 -> {
                            SleepTimer.After(event.minutes, Clock.System.now().toEpochMilliseconds())
                        }

                        else -> {
                            SleepTimer.Off
                        }
                    }
                s.sleep(timer)
                host.update { it.copy(listen = it.listen.copy(sleepOn = timer != SleepTimer.Off)) }
                true
            }

            is ReaderEvent.StepReadAloudSpeed -> {
                s.update {
                    val speed = (it.shaping.speed + if (event.faster) STEP else -STEP).coerceIn(0.5, 3.0)
                    it.copy(shaping = it.shaping.copy(speed = speed).clamped())
                }
                true
            }

            is ReaderEvent.SetAutoButtonReadsAloud -> {
                s.update { it.copy(autoButtonReadsAloud = event.on) }
                true
            }

            ReaderEvent.ToggleReadAloud -> {
                val status = s.state.value.status
                when {
                    status == ListenStatus.Playing || status == ListenStatus.Buffering -> s.pause()
                    status == ListenStatus.Paused -> s.resume()
                    else -> begin(fromStart = false)
                }
                true
            }

            ReaderEvent.StopReadAloud -> {
                continuing = false
                s.stop()
                true
            }

            is ReaderEvent.SkipReadAloud -> {
                if (event.paragraph) s.skipParagraph(event.delta) else s.skip(event.delta)
                true
            }

            else -> {
                false
            }
        }
    }

    // A new voice is heard from the sentence that was being read.
    private suspend fun restartFromHere(s: ReadAloudService) {
        val status = s.state.value.status
        if (status == ListenStatus.Playing || status == ListenStatus.Buffering) {
            s.pause()
            s.resume()
        }
    }

    private companion object {
        const val STEP = 0.1
        const val ADVANCE_TRIES = 3
    }

    override suspend fun onOpened(session: ReaderSession) {
        val s = service ?: return
        mirror(available = s.available)
        val choices = s.voiceChoices()
        host.update { st ->
            st.copy(
                listen =
                    st.listen.copy(
                        voices =
                            choices.map { v ->
                                val tier = if (v.tier == TtsTier.High) "High" else "Basic"
                                ListenVoice(v.id.key, v.displayName, tier, false, false)
                            },
                    ),
            )
        }
        watch()
        // A chapter opened by Read Aloud's own step goes on reading from its top.
        if (continuing && session.ready.kind == ReaderKind.Novel) begin(fromStart = true)
    }

    override suspend fun onClosing() {
        continuing = false
        service?.stop()
    }

    override suspend fun onDestroyed() {
        continuing = false
        service?.stop()
    }

    private suspend fun begin(fromStart: Boolean) {
        val s = service ?: return
        val body = host.current.body as? ReaderBody.Novel ?: return
        val series = host.current.title?.series
        continuing = true
        s.start(
            paragraphs = body.text.paragraphs,
            fraction = if (fromStart) 0.0 else host.current.progress.fraction,
            sourceId = series?.sourceId,
            titleKey = series?.let { "${it.sourceId}|${it.mangaId}" },
        )
    }

    // Steps to the next chapter and reads it from its top. A step refused because a load is in flight is asked again when the load ends.
    private suspend fun advance() {
        repeat(ADVANCE_TRIES) {
            if (!continuing) return
            val from = host.session?.index
            if (host.steps.step(forward = true, cause = StepCause.Button)) {
                if (continuing && host.session?.index != from) begin(fromStart = true)
                return
            }
            host.awaitLoaded()
        }
    }

    private fun mirror(available: Boolean) {
        host.update { it.copy(listen = it.listen.copy(available = available)) }
    }

    // The service's state goes into the reader's, and a finished chapter steps to the next one when the reader asked to go on.
    private fun watch() {
        if (watching) return
        watching = true
        val s = service ?: return
        host.scope.launch(host.lane) {
            s.settings.collect { st ->
                replaces = st.autoButtonReadsAloud
                host.update {
                    it.copy(
                        listen =
                            it.listen.copy(
                                replacesAutoScroll = st.autoButtonReadsAloud,
                                speed = st.shaping.speed,
                                voices =
                                    it.listen.voices.map { v ->
                                        v.copy(narration = v.key == st.narrationVoice?.key, dialogue = v.key == st.dialogueVoice?.key)
                                    },
                            ),
                    )
                }
            }
        }
        host.scope.launch(host.lane) {
            s.state.collect { now ->
                val place = if (now.status == ListenStatus.Idle) null else s.placeOf(now.index)
                host.update {
                    it.copy(
                        listen =
                            it.listen.copy(
                                status = now.status,
                                index = now.index,
                                count = now.count,
                                error = now.error,
                                paragraph = place?.paragraph ?: -1,
                                rangeStart = place?.start ?: 0,
                                rangeEnd = place?.end ?: 0,
                            ),
                    )
                }
                if (now.status == ListenStatus.Finished && continuing && !advancing && s.autoAdvance()) {
                    advancing = true
                    host.scope.launch(host.lane) {
                        try {
                            advance()
                        } finally {
                            advancing = false
                        }
                    }
                }
            }
        }
    }
}
