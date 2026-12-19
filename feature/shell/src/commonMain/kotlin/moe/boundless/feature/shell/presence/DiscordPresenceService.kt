package moe.boundless.feature.shell.presence

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.core.model.presence.DiscordActivity
import moe.boundless.core.model.presence.DiscordAppScreen
import moe.boundless.core.model.presence.DiscordCovers
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.preferences.DiscordPresencePreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock

/** The wire to Discord's desktop app: the platform sends the activity over its local socket, or does nothing when Discord is not there. */
public interface DiscordIpc {
    /** Shows [activity]. A Discord that is not running is no error: nothing happens. */
    public suspend fun setActivity(activity: DiscordActivity)

    /** Takes the activity away. */
    public suspend fun clearActivity()
}

/** Tells whether Discord can show a cover. Discord fetches it with no headers and no cookies, so only an address a plain request loads will do. */
public fun interface CoverVetter {
    /** True when a plain request for [url] answers with an image. */
    public suspend fun vet(url: String): Boolean
}

/** The ipc of a platform with no Discord: every call does nothing. */
public object NoDiscordIpc : DiscordIpc {
    override suspend fun setActivity(activity: DiscordActivity): Unit = Unit

    override suspend fun clearActivity(): Unit = Unit
}

/** The vetter of a platform that cannot check: no cover is trusted, so the app icon shows. */
public object NoCoverVetter : CoverVetter {
    override suspend fun vet(url: String): Boolean = false
}

/**
 * Turns "the reader opened a chapter" and "the reader changed tab" into Discord activity (the Flutter `DiscordPresenceController`),
 * owning every decision so the callers make one call each way: [DiscordPresencePreferences.enabled], the Discord level of Source
 * Safety, the cover vetting, the timer that counts how long a title has been open, and the card of a tab when no reader is open. The
 * wire ([DiscordIpc]) stays a dumb sender. Incognito is the reader's decision: it never calls [reading] while history is paused.
 *
 * Turning the switch off clears the activity and turning it on shows the card again. Raising the hide level mid read pulls the card.
 */
public class DiscordPresenceService internal constructor(
    private val preferences: DiscordPresencePreferences,
    private val content: ContentAccess,
    private val installed: InstalledSourceRepository,
    private val ipc: DiscordIpc,
    private val vetter: CoverVetter,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
    private val appearance: AppearancePreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val lock = Mutex()

    private var lastScreen: DiscordAppScreen? = null
    private var reading: ReadingSession? = null
    private val startedAt = HashMap<String, Long>()
    private var lastPagePublish = 0L
    private var icon: String = DiscordActivities.APP_ICON_URL
    private val vetted = LinkedHashMap<String, Boolean>()

    /** The covers being asked for now, so chapters opened while a request runs do not ask again. */
    private val vetting = HashSet<String>()

    init {
        scope.launch {
            runDetached(onFailure = {}) {
                preferences.enabled.distinctUntilChanged().collect { on ->
                    if (on) republish() else lock.withLock { quietly { ipc.clearActivity() } }
                }
            }
        }
        scope.launch {
            runDetached(onFailure = {}) {
                // The card's icon follows the accent: a change swaps the icon and shows the card again.
                appearance.settings.map { DiscordActivities.iconUrl(it.accentId) }.distinctUntilChanged().collect { next ->
                    val changed = lock.withLock { (icon != next).also { icon = next } }
                    if (changed && isEnabled()) republish()
                }
            }
        }
        scope.launch {
            runDetached(onFailure = {}) {
                combine(content.rules, installed.installed) { rules, sources -> SafetyLens.of(rules, sources) }
                    .distinctUntilChanged()
                    .collect { lens ->
                        val current = lock.withLock { reading }
                        if (current != null && hides(lens, current)) stopReading()
                    }
            }
        }
    }

    /** The reader is on [screen] (a tab). Shown whenever no reader is open; remembered for when one closes. */
    public suspend fun screen(screen: DiscordAppScreen) {
        lock.withLock {
            lastScreen = screen
            if (!isEnabled() || reading != null) return
            publish(DiscordActivities.screen(screen, icon))
        }
    }

    /** A chapter of [session] is on screen. */
    public suspend fun reading(session: ReadingSession) {
        val lens = currentLens()
        val normalized = DiscordCovers.normalize(session.coverUrl)
        val ask =
            lock.withLock {
                if (!isEnabled()) return
                if (hides(lens, session)) {
                    // A title the level hides is not shown at all, and what was showing goes back to the tab underneath.
                    reading = null
                    startedAt.clear()
                    showScreenOrClear()
                    return
                }
                reading = session
                // Kept per title, not reset on every chapter, so the timer reads how long the title has been open.
                val key = key(session.series)
                val started = startedAt.getOrPut(key) { clock.now().epochSeconds }
                val cover = normalized?.takeIf { vetted[it] == true }
                publish(card(session, cover, started))
                normalized != null && !vetted.containsKey(normalized) && vetting.add(normalized)
            }
        // Unknown: the app icon shows until the plain request says the cover loads, and a good cover swaps in with the timer kept.
        // The request runs on this service's own scope: the reader opens the chapter after this returns, and it waited on the
        // cover's host (up to its timeout) when the request ran here.
        if (ask && normalized != null) scope.launch { vet(normalized) }
    }

    private suspend fun vet(normalized: String) {
        var ok = false
        runDetached(onFailure = {}) { ok = vetter.vet(normalized) }
        lock.withLock {
            vetting -= normalized
            if (vetted.size >= MAX_VETTED) vetted.remove(vetted.keys.first())
            vetted[normalized] = ok
            val current = reading
            if (ok && isEnabled() && current != null && DiscordCovers.normalize(current.coverUrl) == normalized) {
                publish(card(current, normalized, startedAt[key(current.series)] ?: clock.now().epochSeconds))
            }
        }
    }

    /**
     * The page in view moved. Updates the card's second line ("Chapter 3 · Page 5 of 20") when this is the chapter on show, at most
     * once every [PAGE_UPDATE_SECONDS], because Discord rate limits activity updates and a fast flip should not drop the card.
     */
    public suspend fun page(session: ReadingSession) {
        lock.withLock {
            val current = reading ?: return
            if (!isEnabled() || current.chapterId != session.chapterId || key(current.series) != key(session.series)) return
            val now = clock.now().epochSeconds
            if (now - lastPagePublish < PAGE_UPDATE_SECONDS) return
            lastPagePublish = now
            reading = session
            val cover = DiscordCovers.normalize(session.coverUrl)?.takeIf { vetted[it] == true }
            publish(card(session, cover, startedAt[key(session.series)] ?: now))
        }
    }

    /** The reader closed or went to the background: the tab underneath shows again, or nothing when there is none. */
    public suspend fun stopReading() {
        lock.withLock {
            reading = null
            startedAt.clear()
            if (isEnabled()) showScreenOrClear()
        }
    }

    private suspend fun republish() {
        lock.withLock {
            val session = reading
            if (session != null) {
                val cover = DiscordCovers.normalize(session.coverUrl)?.takeIf { vetted[it] == true }
                publish(card(session, cover, startedAt[key(session.series)] ?: clock.now().epochSeconds))
            } else {
                showScreenOrClear()
            }
        }
    }

    private suspend fun showScreenOrClear() {
        val screen = lastScreen
        if (screen != null) publish(DiscordActivities.screen(screen, icon)) else quietly { ipc.clearActivity() }
    }

    private suspend fun publish(activity: DiscordActivity) {
        quietly { ipc.setActivity(activity) }
    }

    private fun card(
        session: ReadingSession,
        cover: String?,
        started: Long,
    ): DiscordActivity =
        DiscordActivities.reading(
            series = session.series,
            title = session.title,
            chapterLabel = session.chapterLabel,
            sourceName = session.sourceLabel,
            cover = cover,
            startedAtEpochSeconds = started,
            page = session.page,
            pageCount = session.pageCount,
            icon = icon,
        )

    private suspend fun isEnabled(): Boolean = preferences.enabled.first()

    private suspend fun currentLens(): SafetyLens = SafetyLens.of(content.rules.first(), installed.installed.first())

    private fun hides(
        lens: SafetyLens,
        session: ReadingSession,
    ): Boolean = lens.hides(SafetySurface.DiscordPresence, session.series.sourceId, session.contentRating, mangaId = session.series.mangaId)

    private fun key(series: SeriesRef): String = "${series.sourceId}/${series.mangaId}"

    // The wire is a best effort: a socket that fails is the same as Discord being closed.
    private suspend fun quietly(block: suspend () -> Unit) {
        runDetached(onFailure = {}) { block() }
    }

    private companion object {
        const val MAX_VETTED = 300
        const val PAGE_UPDATE_SECONDS = 15L
    }
}
