package moe.boundless.feature.shell

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.core.preferences.SidebarPreferences

/**
 * State holder of the Navigation page: which tabs the shell shows and in what order, the switches around them, and whether a
 * tablet docks the sidebar. Every event is one atomic write to the stores the shell reads, so the shell follows at once. A
 * write finishes even when the reader leaves the page.
 *
 * A bar holds [NavLayout.BAR_CAPACITY] tabs, so turning a tab on while it is full is a replacement, never an addition: the page
 * asks which shown tab gives its place up and the two trade places in one write. A docked sidebar ([docked]: a Mac, the Windows
 * app) has room for every tab and keeps the plain switch.
 */
public class NavigationSettingsViewModel internal constructor(
    private val layouts: NavLayoutPreferences,
    private val sidebars: SidebarPreferences,
    docked: Boolean = false,
    layers: Boolean = false,
) : ScreenViewModel<NavigationSettingsUiState, NavigationSettingsEvent>() {
    // With pairs the bar still holds five tabs, but a tab turned on past them is a double tap partner and replaces nothing.
    private val capacity: Int? = if (docked || layers) null else NavLayout.BAR_CAPACITY
    private val barSize: Int? = if (!docked && layers) NavLayout.BAR_CAPACITY else null
    private val mutableState = MutableStateFlow(NavigationSettingsUiState())
    override val state: StateFlow<NavigationSettingsUiState> = mutableState.asStateFlow()

    // The tab turned on while the bar was full, until the reader names the tab it replaces or backs out.
    private val waiting = MutableStateFlow<AppTab?>(null)

    init {
        viewModelScope.launch {
            combine(layouts.layout, sidebars.preference, waiting) { layout, preference, tab ->
                layout.toState(preference, capacity, tab, barSize)
            }.collect { next -> mutableState.update { next } }
        }
    }

    override fun onEvent(event: NavigationSettingsEvent) {
        // A question about one tab goes stale as soon as the reader does anything else.
        if (event !is NavigationSettingsEvent.SetTabHidden && event !is NavigationSettingsEvent.ReplaceTab) waiting.value = null
        when (event) {
            is NavigationSettingsEvent.MoveTab -> {
                edit { it.moved(event.oldIndex, event.newIndex) }
            }

            is NavigationSettingsEvent.MoveTabUp -> {
                edit { it.movedBy(event.tab, -1) }
            }

            is NavigationSettingsEvent.MoveTabDown -> {
                edit { it.movedBy(event.tab, 1) }
            }

            is NavigationSettingsEvent.SetTabHidden -> {
                setTabHidden(event.tab, event.hidden)
            }

            is NavigationSettingsEvent.ReplaceTab -> {
                replaceTab(event.tab, event.replaced)
            }

            is NavigationSettingsEvent.SetPair -> {
                setPair(event.tab, event.partner)
            }

            NavigationSettingsEvent.CancelReplacement -> {
                waiting.value = null
            }

            NavigationSettingsEvent.RestoreDefaultTabs -> {
                edit { it.withTabsRestored() }
            }

            is NavigationSettingsEvent.SetHideBarOnScroll -> {
                edit { it.copy(hideBarOnScroll = event.enabled) }
            }

            is NavigationSettingsEvent.SetContinueButton -> {
                edit { it.copy(continueButton = event.enabled) }
            }

            is NavigationSettingsEvent.SetConfirmExit -> {
                edit { it.copy(confirmExit = event.enabled) }
            }

            is NavigationSettingsEvent.SetSidebarPreference -> {
                uninterrupted { sidebars.setPreference(event.preference) }
            }
        }
    }

    private fun setTabHidden(
        tab: AppTab,
        hidden: Boolean,
    ) {
        if (tab.alwaysShown) return
        val row = mutableState.value.rows.firstOrNull { it.tab == tab } ?: return
        val limit = capacity
        val needsRoom = !hidden && row.hidden && limit != null && mutableState.value.shownCount >= limit
        if (needsRoom) {
            waiting.value = tab
        } else {
            waiting.value = null
            edit { it.withHidden(tab, hidden, barSize) }
        }
    }

    private fun setPair(
        tab: AppTab,
        partner: AppTab?,
    ) {
        val size = barSize ?: return
        edit { it.withPairChosen(tab, partner, size) }
    }

    private fun replaceTab(
        tab: AppTab,
        replaced: AppTab,
    ) {
        val question = mutableState.value.replacement
        waiting.value = null
        // The event answers the question that waits, and only a tab it offered gives its place up: a shown tab the bar leaves
        // out would hand its place in the order to the new tab and cut it from the bar.
        if (question == null || question.tab != tab || replaced !in question.candidates) return
        edit { it.withReplaced(tab, replaced) }
    }

    // Every write leaves the layout within what the bar holds, so tabs a bar would leave out are never kept shown.
    private fun edit(change: (NavLayout) -> NavLayout) {
        val limit = capacity
        uninterrupted { layouts.update { layout -> change(layout).let { if (limit == null) it else it.capped(limit) } } }
    }

    /**
     * Starts [write] at once and lets it finish when the reader leaves the page. A write that waited to be dispatched could be
     * cancelled before it began, so a tap just before going back would be lost.
     */
    private fun uninterrupted(write: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { write() } }
    }
}

private fun NavLayout.movedBy(
    tab: AppTab,
    step: Int,
): NavLayout {
    val index = tabOrder.indexOf(tab)
    if (index < 0) return this
    val target = index + step
    if (target !in tabOrder.indices) return this
    return moved(index, target)
}

private fun NavLayout.toState(
    preference: SidebarPreference,
    capacity: Int?,
    waiting: AppTab?,
    barSize: Int? = null,
): NavigationSettingsUiState {
    val shown = visibleTabs
    val left =
        if (capacity != null) {
            leftOut(capacity)
        } else if (barSize != null) {
            leftOut(barSize)
        } else {
            emptyList()
        }
    val full = capacity != null && shown.size >= capacity
    // The shown tabs the bar really draws are the ones that can give a place up.
    val candidates = (if (capacity == null) shown else barTabs(capacity)).filterNot { it.alwaysShown }
    val replacement = waiting?.takeIf { full && isHidden(it) && candidates.isNotEmpty() }?.let { TabReplacement(it, candidates) }
    return NavigationSettingsUiState(
        isLoaded = true,
        rows = tabOrder.map { TabRow(tab = it, hidden = isHidden(it), locked = it.alwaysShown, leftOut = it in left) },
        capacity = capacity,
        barSize = barSize,
        pairRows =
            if (barSize == null || left.isEmpty()) {
                emptyList()
            } else {
                pairsFor(barSize).let { pairs -> barTabs(barSize).map { PairRow(it, pairs[it], partnerChoices(it, left)) } }
            },
        shownCount = shown.size,
        replacement = replacement,
        isCustom = isCustom,
        hideBarOnScroll = hideBarOnScroll,
        continueButton = continueButton,
        confirmExit = confirmExit,
        sidebarPreference = preference,
    )
}
