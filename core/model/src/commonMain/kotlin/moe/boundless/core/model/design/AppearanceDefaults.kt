package moe.boundless.core.model.design

/** The settings a fresh install starts from. */
public object AppearanceDefaults {
    /**
     * The settings for a first run on [platform] with no stored document: the plain defaults, except a Mac starts in Liquid Glass
     * and AMOLED (the Flutter `migrateMacLook` for a new install).
     */
    public fun firstRun(platform: LookPlatform): AppearanceSettings =
        when (platform) {
            LookPlatform.Mac -> AppearanceSettings(mode = AppearanceMode.Amoled, finish = ChromeFinish.Glass)
            LookPlatform.Android, LookPlatform.Ios, LookPlatform.Windows -> AppearanceSettings()
        }
}
