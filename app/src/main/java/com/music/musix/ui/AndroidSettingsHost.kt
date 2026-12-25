package com.music.musix.ui

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import com.music.musix.AppIcon
import com.music.musix.R
import com.music.musix.data.LocalMediaRepository
import com.music.musix.data.settings.AppSettings
import com.music.musix.data.settings.BitPerfectMode
import com.music.musix.playback.AudioCache
import com.music.musix.playback.AudioOutputStatus
import com.music.musix.playback.audio.bitperfect.BitPerfectOutput
import com.music.musix.ui.components.languageDisplayNameRes
import com.music.musix.ui.screens.AudioOutputInfo
import com.music.musix.ui.screens.BitPerfectUi
import com.music.musix.ui.screens.DacVolumeUi
import com.music.musix.ui.screens.LocalMusicFolder
import com.music.musix.ui.screens.ROW_INSET
import com.music.musix.ui.screens.SettingsHost
import com.music.musix.ui.screens.SettingsRow
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

object AndroidSettingsHost : SettingsHost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
    }

    override val hasDirectSourceStream: Boolean get() = true
    override val bitPerfect: StateFlow<BitPerfectUi> = combine(
        BitPerfectOutput.status,
        BitPerfectOutput.ready,
        BitPerfectOutput.hardwareVolume,
    ) { status, ready, volume ->
        BitPerfectUi(
            supported = BitPerfectMode.entries.filterTo(mutableSetOf()) {
                when (it) {
                    BitPerfectMode.OFF, BitPerfectMode.USB_DIRECT -> true
                    BitPerfectMode.USB_ANDROID -> Build.VERSION.SDK_INT >= 34
                    BitPerfectMode.DAP_EXCLUSIVE -> Build.VERSION.SDK_INT >= 27
                }
            },
            ready = ready,
            active = status.active,
            deviceName = status.deviceName,
            sampleRateHz = status.sampleRateHz,
            outputBits = status.outputBits,
            exact = status.exact,
            dacLimited = status.dacLimited,
            fallbackReason = status.fallbackReason,
            dacVolume = volume?.let { DacVolumeUi(it.minDb, it.maxDb, it.currentDb) },
        )
    }.stateIn(scope, SharingStarted.Eagerly, BitPerfectUi(supported = emptySet()))

    override fun setDacVolumeDb(db: Double) = BitPerfectOutput.setHardwareVolume(db)

    override val audioOutput: StateFlow<AudioOutputInfo?> = AudioOutputStatus.current
        .map(::outputInfo)
        .stateIn(scope, SharingStarted.Eagerly, outputInfo(AudioOutputStatus.current.value))

    override val dspAvailable: StateFlow<Boolean> = AudioOutputStatus.current
        .map { it.dspAvailable }
        .stateIn(scope, SharingStarted.Eagerly, AudioOutputStatus.current.value.dspAvailable)

    /** Hands the device's own effect panel this app's audio session. */
    override val openSystemEqualizer: () -> Unit = {
        appContext?.let { context ->
            val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, AppSettings.audioSessionId.value)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, context.getString(R.string.no_equalizer), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun outputInfo(status: AudioOutputStatus.Snapshot) = AudioOutputInfo(
        summary = buildString {
            append(status.sink)
            append(" · ")
            append(status.deviceName)
            (status.actualSampleRateHz ?: status.sampleRatesHz.firstOrNull())
                ?.let { append(" · ${it / 1000.0} kHz") }
            append(" · ")
            append(AudioOutputStatus.encodingLabel(status))
        },
        isUsb = status.isUsb,
        isFloat = status.actualEncoding == AudioFormat.ENCODING_PCM_FLOAT,
    )

    override val hasDownloads get() = true
    override val hasSongCache get() = true
    override val hasCacheFolder get() = true
    override val hasBackgroundService get() = true
    override val appIconRow: (@Composable () -> Unit) = { AppIconPicker() }

    override val openUrl: (String) -> Unit = { url ->
        val context = appContext
        if (context != null) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            }
        }
    }

    @Composable
    override fun versionName(): String {
        val context = LocalContext.current
        return remember(context) {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "1.0"
        }
    }

    @Composable
    override fun appLanguageName(): String {
        val tag = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            ?: Locale.getDefault().toLanguageTag()
        return stringResource(languageDisplayNameRes(tag))
    }


    @Composable
    override fun rememberLocalFolder(uri: String): LocalMusicFolder {
        val context = LocalContext.current
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
            if (folder == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    folder,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            AppSettings.setLocalMusicFolderUri(folder.toString())
        }
        return LocalMusicFolder(LocalMediaRepository.selectedFolderLabel(uri)) { picker.launch(null) }
    }

    @Composable
    override fun rememberExportDownloadsFolder(uri: String): LocalMusicFolder {
        val context = LocalContext.current
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
            if (folder == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    folder,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            AppSettings.setExportDownloadsFolderUri(folder.toString())
        }
        return LocalMusicFolder(LocalMediaRepository.selectedFolderLabel(uri)) { picker.launch(null) }
    }

    override fun clearSongCache() {
        val context = appContext ?: return
        AudioCache.clear {
            Toast.makeText(context, context.getString(R.string.song_cache_cleared), Toast.LENGTH_SHORT).show()
        }
    }

    override fun clearImageCache() {
        val context = appContext ?: return
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
        Toast.makeText(context, context.getString(R.string.image_cache_cleared), Toast.LENGTH_SHORT).show()
    }

    /** Songs, canvas clips, artwork, and the share and remote-artwork leftovers; downloads stay. */
    override fun clearAllCache() {
        val context = appContext ?: return
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        AudioCache.clear {
            Thread {
                com.music.musix.data.canvas.CanvasCache.clear()
                loader.diskCache?.clear()
                // Artist pages' Apple art (and its video's address) and signatures: looked up afresh next visit.
                com.music.musix.data.canvas.AppleArtistArtRepository.clear()
                com.music.musix.data.canvas.ArtistSignatureRepository.clear()
                listOf("remote_art", "shared").forEach { java.io.File(context.cacheDir, it).deleteRecursively() }
            }.start()
            Toast.makeText(context, context.getString(R.string.all_cache_cleared), Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun AppIconPicker() {
    val context = LocalContext.current
    var selectedIcon by remember { mutableStateOf(AppIcon.current(context)) }
    SettingsRow(icon = Icons.Rounded.Apps, title = stringResource(R.string.app_icon))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppIcon.entries.forEach { option ->
            val selected = option == selectedIcon
            val tile = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .width(76.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        if (selectedIcon != option) {
                            selectedIcon = option
                            AppIcon.apply(context, option)
                        }
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(tile)
                        .then(
                            if (selected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, tile)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(option.previewRes),
                        contentDescription = stringResource(option.labelRes),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Text(
                    text = stringResource(option.labelRes),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
