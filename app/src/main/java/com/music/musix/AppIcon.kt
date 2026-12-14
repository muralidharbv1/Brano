package com.music.musix

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter; exactly one is enabled at a time.
 *
 * Two icons are drawn in the app — the shipped [Default] and the dark glass
 * one, named simply "Dark". Everything after them is a picture the user handed
 * in: a full-bleed image used as an adaptive icon's background, with no label
 * under it in the picker, so the row is the icons themselves and nothing else.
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
    ),

    Pick01("LauncherPick01", R.mipmap.ic_pick_01, 0, R.drawable.ic_pick_01),
    Pick02("LauncherPick02", R.mipmap.ic_pick_02, 0, R.drawable.ic_pick_02),
    Pick03("LauncherPick03", R.mipmap.ic_pick_03, 0, R.drawable.ic_pick_03),
    Pick04("LauncherPick04", R.mipmap.ic_pick_04, 0, R.drawable.ic_pick_04),
    Pick05("LauncherPick05", R.mipmap.ic_pick_05, 0, R.drawable.ic_pick_05),
    Pick06("LauncherPick06", R.mipmap.ic_pick_06, 0, R.drawable.ic_pick_06),
    Pick07("LauncherPick07", R.mipmap.ic_pick_07, 0, R.drawable.ic_pick_07),
    Pick08("LauncherPick08", R.mipmap.ic_pick_08, 0, R.drawable.ic_pick_08),
    Pick09("LauncherPick09", R.mipmap.ic_pick_09, 0, R.drawable.ic_pick_09),
    Pick10("LauncherPick10", R.mipmap.ic_pick_10, 0, R.drawable.ic_pick_10),
    Pick11("LauncherPick11", R.mipmap.ic_pick_11, 0, R.drawable.ic_pick_11),
    Pick12("LauncherPick12", R.mipmap.ic_pick_12, 0, R.drawable.ic_pick_12),
    Pick13("LauncherPick13", R.mipmap.ic_pick_13, 0, R.drawable.ic_pick_13),
    Pick14("LauncherPick14", R.mipmap.ic_pick_14, 0, R.drawable.ic_pick_14),
    Pick15("LauncherPick15", R.mipmap.ic_pick_15, 0, R.drawable.ic_pick_15),
    Pick16("LauncherPick16", R.mipmap.ic_pick_16, 0, R.drawable.ic_pick_16),
    Pick17("LauncherPick17", R.mipmap.ic_pick_17, 0, R.drawable.ic_pick_17),
    Pick18("LauncherPick18", R.mipmap.ic_pick_18, 0, R.drawable.ic_pick_18),
    Pick19("LauncherPick19", R.mipmap.ic_pick_19, 0, R.drawable.ic_pick_19),
    Pick20("LauncherPick20", R.mipmap.ic_pick_20, 0, R.drawable.ic_pick_20),
    Pick21("LauncherPick21", R.mipmap.ic_pick_21, 0, R.drawable.ic_pick_21),
    Pick22("LauncherPick22", R.mipmap.ic_pick_22, 0, R.drawable.ic_pick_22),
    Pick23("LauncherPick23", R.mipmap.ic_pick_23, 0, R.drawable.ic_pick_23),
    Pick24("LauncherPick24", R.mipmap.ic_pick_24, 0, R.drawable.ic_pick_24),
    Pick25("LauncherPick25", R.mipmap.ic_pick_25, 0, R.drawable.ic_pick_25);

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
