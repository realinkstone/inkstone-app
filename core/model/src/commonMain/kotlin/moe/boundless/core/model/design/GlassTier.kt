package moe.boundless.core.model.design

/** How glass is drawn right now. */
public enum class GlassTier {
    /** No glass: solid surfaces. */
    Flat,

    /** Glass faked with translucent fills and no backdrop blur. The only tier on Android. */
    Painted,

    /** The OS's own glass. Apple only, on iOS and macOS 26 and newer. */
    Real,
}
