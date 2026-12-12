package com.music.musix.ui.screens

import androidx.compose.runtime.Composable
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One line describing the audio output ("sink · device · 48 kHz · PCM 16"), and the two facts rows branch on. */
class AudioOutputInfo(val summary: String, val isUsb: Boolean, val isFloat: Boolean)

/**
 * What the bit-perfect output is doing, for Settings: the modes this phone can
 * use, whether lossless tracks will go to it ([ready] fades the rows it
 * bypasses), and the playing track's verdict.
 */
class BitPerfectUi(
    val supported: Set<com.music.musix.data.settings.BitPerfectMode>,
    val ready: Boolean = false,
    val active: Boolean = false,
    val deviceName: String? = null,
    val sampleRateHz: Int = 0,
    val outputBits: Int = 0,
    val exact: Boolean = true,
    val dacLimited: Boolean = false,
    val fallbackReason: String? = null,
    /** The DAC's own volume while direct USB output holds it; null otherwise. */
    val dacVolume: DacVolumeUi? = null,
)

class DacVolumeUi(val minDb: Double, val maxDb: Double, val currentDb: Double)


class LocalMusicFolder(val label: String?, val pick: () -> Unit)

/**
 * What [SettingsScreen] needs from the platform. Every default is "not available", and the
 * row behind it is hidden — which is how iOS runs; Android installs the real thing at start.
 */
interface SettingsHost {
    /** Whether the mini player can show a music video, which offers its setting. */
    /** null hides the Dolby Atmos row; otherwise whether this device can decode it. */
    val playsDolbyAtmos: Boolean? get() = null
    /** null hides the output-precision and USB DAC rows. */
    val audioOutput: StateFlow<AudioOutputInfo?> get() = NO_OUTPUT
    /** false shows the "equaliser can't touch a bitstream" notice. */
    val dspAvailable: StateFlow<Boolean> get() = DSP_AVAILABLE
    /** null hides the "system equaliser" row. */
    val openSystemEqualizer: (() -> Unit)? get() = null
    val hasDownloads: Boolean get() = false
    /** false hides "Export compatible downloads" (the Music/MusiX folder), which only Android has. */
    val hasExportDownloads: Boolean get() = true
    /** Whether this platform's player implements Direct Source Stream (Android only). */
    val hasDirectSourceStream: Boolean get() = false
    /** null hides Bit-perfect output and its rows (iOS); see [BitPerfectUi]. */
    val bitPerfect: StateFlow<BitPerfectUi>? get() = null
    /** Sets the DAC's own attenuator while direct USB output holds it. */
    fun setDacVolumeDb(db: Double) {}
    val hasSongCache: Boolean get() = false
    /** false hides "Show cache folder": only Android lists cached songs as a library folder. */
    val hasCacheFolder: Boolean get() = false
    val hasBackgroundService: Boolean get() = false
    /**
     * false hides the rows that only drive Android's playback service: streaming quality ceilings,
     * prefer music only, loudness, crossfade / automix, don't repeat, hide status bar, version alignment.
     */
    val hasEngineOptions: Boolean get() = true
    /** false hides the crossfade slider; it follows [hasEngineOptions] unless a host has its own crossfade. */
    val hasCrossfade: Boolean get() = hasEngineOptions
    /** false hides the Automix switch and its performance picker. */
    val hasAutomix: Boolean get() = hasEngineOptions
    /** false hides just the Wi-Fi / mobile-data streaming-quality rows, which are what addons are asked at. */
    val hasQualityOptions: Boolean get() = hasEngineOptions
    /** false hides the Liquid Glass switch: it gates Android's own nav bar, which iOS replaces with the always-glass GlassNavBar. */
    val hasLiquidGlassOption: Boolean get() = true
    val appIconRow: (@Composable () -> Unit)? get() = null
    /** Android only: the lock-screen player's switch and the permissions it needs. */
    val lockScreenRow: (@Composable () -> Unit)? get() = null

    /** Open a web link in the browser. Null hides the GitHub / Developer rows. */
    val openUrl: ((String) -> Unit)? get() = null

    @Composable fun versionName(): String = ""
    @Composable fun appLanguageName(): String = ""
    @Composable fun rememberLocalFolder(uri: String): LocalMusicFolder? = null
    @Composable fun rememberExportDownloadsFolder(uri: String): LocalMusicFolder? = null
    fun clearSongCache() {}
    fun clearImageCache() {}
    /** Song, video and image caches and leftover temporary files: everything the app can fetch again. */
    fun clearAllCache() {}
}

private val DSP_AVAILABLE = MutableStateFlow(true)
private val NO_OUTPUT = MutableStateFlow<AudioOutputInfo?>(null)

object SettingsExtras {
    @Volatile
    var host: SettingsHost = object : SettingsHost {}
}
