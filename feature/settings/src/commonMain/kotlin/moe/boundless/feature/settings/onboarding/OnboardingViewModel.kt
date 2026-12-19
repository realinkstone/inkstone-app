package moe.boundless.feature.settings.onboarding

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.core.preferences.AppearancePreferences

/** What the app root needs to decide whether the first run introduction is in front of the app. */
public data class OnboardingUiState(
    /** [OnboardingStatus.Unknown] until the store is read, so a fresh install draws nothing before it knows. */
    val status: OnboardingStatus = OnboardingStatus.Unknown,
)

/** What the introduction can do. The choices on its steps are the Appearance events, sent to the Appearance state holder. */
public sealed interface OnboardingEvent {
    /** Ends the introduction, finished or skipped. It never shows again. */
    public data object Finish : OnboardingEvent
}

/**
 * State holder of the first run introduction (the Flutter `OnboardingGate`). It only follows whether the introduction is still
 * to show and ends it: the accent, display mode and app icon it offers are stored by the Appearance state holder, so a choice made
 * here is the same setting as the one on the Appearance page.
 */
public class OnboardingViewModel internal constructor(
    private val preferences: AppearancePreferences,
    private val errorLog: ErrorLog,
) : ScreenViewModel<OnboardingUiState, OnboardingEvent>() {
    private val mutableState = MutableStateFlow(OnboardingUiState())
    override val state: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            runDetached(onFailure = { errorLog.record("The introduction could not be read: ${it.message ?: it}") }) {
                preferences.onboarding.collect { status -> mutableState.update { it.copy(status = status) } }
            }
        }
    }

    override fun onEvent(event: OnboardingEvent) {
        when (event) {
            OnboardingEvent.Finish -> {
                viewModelScope.launch {
                    runDetached(onFailure = { errorLog.record("The introduction could not be ended: ${it.message ?: it}") }) {
                        preferences.completeOnboarding()
                    }
                }
            }
        }
    }
}
