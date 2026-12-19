package moe.boundless.kmp.settings.appearance.icon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import moe.boundless.kmp.R

/**
 * One launcher icon the person can pick: the Mint R in one accent, gold first. Each is an activity alias of the main
 * activity, so choosing one enables its alias and disables the others, and the launcher shows that alias's icon.
 */
internal enum class AppIconVariant(
    /** The id the Flutter app stored for it, so a restored choice means the same icon. */
    val storedId: String,
    /** The alias class name, relative to the app package. */
    val alias: String,
    @StringRes val label: Int,
    /** The art the picker draws as the preview. */
    @DrawableRes val art: Int,
    /** The accent of the letter, for the shortcut glyphs. */
    val tint: Int,
) {
    Boundless("boundless", "IconBoundless", R.string.appearance_app_icon_boundless, R.drawable.ic_launcher_art, 0xFFD9B25A.toInt()),
    Nova("nova", "IconNova", R.string.appearance_app_icon_nova, R.drawable.ic_launcher_art_nova, 0xFFD58A5E.toInt()),
    Ember("ember", "IconEmber", R.string.appearance_app_icon_ember, R.drawable.ic_launcher_art_ember, 0xFFE5714A.toInt()),
    Blossom("blossom", "IconBlossom", R.string.appearance_app_icon_blossom, R.drawable.ic_launcher_art_blossom, 0xFFE88AA6.toInt()),
    Royal("royal", "IconRoyal", R.string.appearance_app_icon_royal, R.drawable.ic_launcher_art_royal, 0xFFAB8CF0.toInt()),
    Reverse("reverse", "IconReverse", R.string.appearance_app_icon_reverse, R.drawable.ic_launcher_art_reverse, 0xFF8AA0F2.toInt()),
    Ink("ink", "IconInk", R.string.appearance_app_icon_ink, R.drawable.ic_launcher_art_ink, 0xFF79C3E6.toInt()),
    Mint("mint", "IconMint", R.string.appearance_app_icon_mint, R.drawable.ic_launcher_art_mint, 0xFF5FC49A.toInt()),
    Monochrome(
        "monochrome",
        "IconMonochrome",
        R.string.appearance_app_icon_monochrome,
        R.drawable.ic_launcher_art_monochrome,
        0xFFC3C7CC.toInt(),
    ),

    // The alias keeps its old name: a launcher holds the icon by it, and a renamed alias would leave a Bone user with no icon.
    Bone("bone", "IconVoid", R.string.appearance_app_icon_bone, R.drawable.ic_launcher_art_bone, 0xFFECE7DB.toInt()),
}

/** Reads and switches the launcher icon. */
internal object AppIcons {
    /** The icon the manifest enables out of the box: gold. */
    val DEFAULT: AppIconVariant = AppIconVariant.Boundless

    /** The variant that is enabled now: the one whose alias the launcher shows, gold when none says so. */
    fun current(context: Context): AppIconVariant {
        val manager = context.packageManager
        return AppIconVariant.entries.firstOrNull { variant ->
            val state = manager.getComponentEnabledSetting(component(context, variant))
            state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (variant == DEFAULT && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        } ?: DEFAULT
    }

    /** Makes [variant] the launcher icon: its alias on, every other off, without stopping the app. */
    fun select(
        context: Context,
        variant: AppIconVariant,
    ) {
        val manager = context.packageManager
        // The new one first, so there is never a moment with no launcher entry.
        manager.setComponentEnabledSetting(
            component(context, variant),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (other in AppIconVariant.entries) {
            if (other == variant) continue
            manager.setComponentEnabledSetting(
                component(context, other),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    private fun component(
        context: Context,
        variant: AppIconVariant,
    ) = ComponentName(context.packageName, "$PACKAGE.${variant.alias}")

    // The package of the code, which the manifest's relative alias names are made from. The application id is another thing.
    private const val PACKAGE = "moe.boundless.kmp"
}
