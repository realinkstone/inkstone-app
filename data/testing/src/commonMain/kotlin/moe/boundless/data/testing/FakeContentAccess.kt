package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.data.content.AccountGate
import moe.boundless.data.content.ContentAccess

/** An [AccountGate] a test flips. */
public class FakeAccountGate(
    signedIn: Boolean = false,
) : AccountGate {
    private val state = MutableStateFlow(signedIn)
    override val signedIn: StateFlow<Boolean> = state

    /** Sets whether the reader is signed in. */
    public fun set(value: Boolean) {
        state.value = value
    }
}

/** A [ContentAccess] whose rules a test sets directly. Starts with the defaults of a fresh install: signed out, locked. */
public class FakeContentAccess(
    initial: ContentRules = ContentRules(),
) : ContentAccess {
    private val state = MutableStateFlow(initial)
    override val rules: Flow<ContentRules> = state

    /** Replaces the rules. */
    public fun set(rules: ContentRules) {
        state.value = rules
    }

    /** The rules of a reader who is signed in and has unlocked restricted content, with [settings] on top. */
    public fun unlockEverything(settings: ContentSettings = ContentSettings()) {
        state.value = ContentRules(settings.copy(unrestrictedUnlocked = true), signedIn = true)
    }
}
