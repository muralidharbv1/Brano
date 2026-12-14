package com.music.musix

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter; exactly one is enabled at a time.
 *
 * Two icons only — the shipped [Default] and the dark glass one, named simply
 * "Dark". Anything else a phone may still have chosen is dropped by
 * [ensureEnabled], which puts [Default] back.
 *
 * [previewRes], where it is set, is the variant's foreground: the finished icon
 * in its own shape, shown as designed rather than through the launcher mask.
 */
enum class AppIcon(
    val alias: String,
    val iconRes: Int,
    val labelRes: Int,
    /** What the picker draws in the tile. Null shows [iconRes] through the launcher mask. */
    val previewRes: Int? = null,
    /** How far the preview is scaled up in its tile; only the inset foreground needs it. */
    val previewScale: Float = 1f,
) {
    Default("LauncherDefault", R.mipmap.ic_launcher, R.string.app_icon_default),
    Dark(
        "LauncherGlassDark",
        R.mipmap.ic_liquid_glass_dark,
        R.string.app_icon_liquid_glass_dark,
        R.mipmap.ic_liquid_glass_dark_foreground,
        1.5f,
    );

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.music.musix.$alias")

    companion object {
        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: Default
        }

        /** Enables [icon] before disabling the rest so there is never a moment with no launcher entry. */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }

        /**
         * Puts the default icon back when no alias is enabled. A build that
         * drops an alias some phones had chosen would otherwise leave the app
         * with no launcher entry at all.
         */
        fun ensureEnabled(context: Context) {
            val pm = context.packageManager
            val anyEnabled = entries.any {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            if (!anyEnabled) apply(context, Default)
        }
    }
}
