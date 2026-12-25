package com.music.musix.data.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class AppSettingsTest {
    /** Keys are hard-coded: they are what Android's `musix_settings` file already holds, so a rename must fail here. */
    @Test
    fun valuesRoundTripUnderTheLegacyKeys() {
        val store = MapSettings()
        AppSettings.init(store, AppSettingsHost())
        AppSettings.setThemeMode(ThemeMode.LIGHT)
        AppSettings.setCrossfadeSeconds(7)
        assertEquals("LIGHT", store.getString("theme_mode", ""))
        assertEquals(7, store.getInt("crossfade_seconds", -1))

        AppSettings.init(store, AppSettingsHost())
        assertEquals(ThemeMode.LIGHT, AppSettings.themeMode.value)
        assertEquals(7, AppSettings.crossfadeSeconds.value)
    }
}
