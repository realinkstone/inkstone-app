package moe.boundless.core.model.design

/** Whether the first run introduction is still to show. */
public enum class OnboardingStatus {
    /** The store has not been read, or a fresh install has not stored its first run settings yet. Nothing is drawn. */
    Unknown,

    /** A fresh install that has not finished or skipped the introduction. */
    Pending,

    /** Finished or skipped, and every install that was made before the introduction existed. */
    Complete,
}
