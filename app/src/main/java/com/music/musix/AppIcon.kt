package com.music.musix

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter; exactly one is enabled at a time.
 */
enum class AppIcon(
    val alias: String,
    val previewRes: Int,
    val labelRes: Int,
) {
    Default("LauncherDefault", R.drawable.ic_launcher_preview_default, R.string.app_icon_default),
    Red("LauncherRed", R.drawable.ic_launcher_preview_red, R.string.app_icon_red);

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

        /** Ensures a valid launcher alias is always enabled (e.g. after upgrading from an older build). */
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
