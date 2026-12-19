package moe.boundless.core.model.design

/** The platform a look resolves for. iPhone and iPad are both [Ios]. */
public enum class LookPlatform {
    /** Android. */
    Android,

    /** iPhone and iPad. */
    Ios,

    /** macOS. */
    Mac,

    /** Windows, drawn by the Compose Desktop app. */
    Windows,
    ;

    /** Whether this is an Apple platform, where glass is the OS's own and needs a new enough OS. */
    public val isApple: Boolean get() = this == Ios || this == Mac

    /** Whether the OS offers a system color for the Wallpaper accent: Android, Mac and Windows. */
    public val offersWallpaperAccent: Boolean get() = this != Ios
}
