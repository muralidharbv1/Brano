package com.music.musix

import okio.Path.Companion.toOkioPath
import android.app.Application
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import com.music.musix.auth.AuthStore
import com.music.musix.data.DebugLog
import com.music.musix.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import com.music.musix.ui.player.AndroidPlayerHost
import com.music.musix.ui.player.PlayerPlatform
import com.music.musix.data.canvas.CanvasCache
import com.music.musix.playback.AudioCache
import com.music.musix.playback.LastPlayed
import com.music.musix.playback.MusicLink
import com.music.musix.playback.BoundedContextPersistence
import com.music.musix.playback.OriginalVersion
import com.music.musix.data.innertube.Innertube
import com.music.musix.data.innertube.AndroidStreamHooks
import com.music.musix.data.settings.AppSettings
import com.music.musix.data.settings.init
import com.music.musix.data.settings.SearchHistory
import com.music.musix.data.sources.SourceRegistry
import com.music.musix.data.sources.AndroidSourcesHost
import com.music.musix.download.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath
import kotlin.concurrent.thread

class MusiXApplication : Application(), SingletonImageLoader.Factory {

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        AppIcon.ensureEnabled(this)
        com.music.musix.ui.theme.SFProDisplay = androidx.compose.ui.text.font.FontFamily(
            androidx.compose.ui.text.font.Font(R.font.sf_pro_display_regular, androidx.compose.ui.text.font.FontWeight.W400),
            androidx.compose.ui.text.font.Font(R.font.sf_pro_display_medium, androidx.compose.ui.text.font.FontWeight.W500),
            androidx.compose.ui.text.font.Font(R.font.sf_pro_display_semibold, androidx.compose.ui.text.font.FontWeight.W600),
            androidx.compose.ui.text.font.Font(R.font.sf_pro_display_bold, androidx.compose.ui.text.font.FontWeight.W700),
            androidx.compose.ui.text.font.Font(R.font.sf_pro_display_heavy, androidx.compose.ui.text.font.FontWeight.W800),
        )
        com.music.musix.ui.theme.HeadingFontFamily = androidx.compose.ui.text.font.FontFamily(
            androidx.compose.ui.text.font.Font(R.font.google_sans_medium, androidx.compose.ui.text.font.FontWeight.W400),
            androidx.compose.ui.text.font.Font(R.font.google_sans_medium, androidx.compose.ui.text.font.FontWeight.W500),
            androidx.compose.ui.text.font.Font(R.font.google_sans_semibold, androidx.compose.ui.text.font.FontWeight.W600),
            androidx.compose.ui.text.font.Font(R.font.google_sans_bold, androidx.compose.ui.text.font.FontWeight.W700),
        )
        com.music.musix.ui.theme.InterfaceFontFamily = androidx.compose.ui.text.font.FontFamily(
            androidx.compose.ui.text.font.Font(R.font.outfit_regular, androidx.compose.ui.text.font.FontWeight.W400),
            androidx.compose.ui.text.font.Font(R.font.outfit_medium, androidx.compose.ui.text.font.FontWeight.W500),
            androidx.compose.ui.text.font.Font(R.font.outfit_semibold, androidx.compose.ui.text.font.FontWeight.W600),
            androidx.compose.ui.text.font.Font(R.font.outfit_bold, androidx.compose.ui.text.font.FontWeight.W700),
        )
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        AndroidStreamHooks.installEarly()
        // Cover files left by an earlier run; the provider rebuilds any it needs.
        com.music.musix.data.local.LocalArtwork.prune(java.io.File(cacheDir, "artcache"))        PlayerPlatform.install(AndroidPlayerHost(this))
        com.music.musix.ui.AppUi.install(com.music.musix.ui.AndroidAppUiHost)
        com.music.musix.ui.screens.DetailExtras.host = com.music.musix.ui.AndroidDetailHost
        com.music.musix.ui.AndroidSettingsHost.install(this)
        com.music.musix.ui.screens.SettingsExtras.host = com.music.musix.ui.AndroidSettingsHost
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
        if (BuildConfig.DEBUG) {
            com.music.musix.playback.smart.AnalysisLog.install { message, error ->
                android.util.Log.w("MusiXAnalysis", message, error)
            }
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        registerShortcuts()
        LyricsTranslation.cacheDir = cacheDir.toOkioPath()
        com.music.musix.data.aifilter.AiSongs.warmUp()
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and between them they are the slowest
        // opens at startup — SourceRegistry's encrypted store most of all.
        // Started only once [AuthStore] exists, because both encrypted stores
        // share one keystore master key and a first launch must not have two
        // threads racing to create it. Joined before onCreate returns, so
        // nothing that runs after startup can see any of them half open.
        val backgroundInit = thread(name = "startup-init") {
            // Tidal/Qobuz broker sessions are secrets, so the encrypted store; wired before the
            // registry builds those sources, which read it.
            com.music.musix.auth.EncryptedPrefs.open(this, "musix_lossless", "musix_lossless_plain").let { prefs ->
                com.music.musix.data.sources.lossless.LosslessStore.read = { prefs.getString(it, null) }
                com.music.musix.data.sources.lossless.LosslessStore.write = { key, value -> prefs.edit().putString(key, value).apply() }
            }
            // A session that ran out while the app was closed is reported (and its source switched off) like any other.
            com.music.musix.data.sources.lossless.LosslessProvider.all.forEach { it.session.reload() }
            // Tidal's DASH manifests, played by ExoPlayer from a file; segment URLs are absolute.
            java.io.File(cacheDir, "lossless-manifests").let { dir ->
                dir.deleteRecursively()
                com.music.musix.data.sources.lossless.LosslessStore.manifestFile = { name, mpd ->
                    dir.mkdirs()
                    android.net.Uri.fromFile(java.io.File(dir, name).apply { writeText(mpd) }).toString()
                }
            }
            SourceRegistry.init(AndroidSourcesHost(this))
            com.music.musix.data.sources.LosslessSource.watchExpiry(CoroutineScope(Dispatchers.Main)) { provider ->
                android.widget.Toast.makeText(
                    this,
                    getString(R.string.lossless_verify_expired_notice, provider.label),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
            // Renews a session before it ends even with the app closed; a failure is a notification.
            com.music.musix.data.sources.LosslessReminderAlarms.install(this, CoroutineScope(Dispatchers.Main))
            AndroidStreamHooks.initInnerTubeX(this)
            // Its own directory: canvas clips are looping video, not audio, and
            // belong in a cache AudioCache's own limit and eviction policy were
            // never sized for. See CanvasCache's doc for why this one exists at
            // all — it is the fix for canvas clips re-fetching the same few
            // seconds of video from the network on every loop.
            CanvasCache.init(this)
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        // Which account that cookie actually acts as. Read here rather than on
        // demand so the answer is usually in hand before the first request needs
        // it: a play registered under the wrong account is indistinguishable, to
        // the listener, from one that was never registered at all. Fire and
        // forget — every caller works without it, just less precisely.
        if (restoredSession != null) {
            // After the cookie, never before: setting the cookie clears any
            // channel the last session was acting as, so restoring the choice
            // first would restore it into the value about to be wiped.
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        // Falls back to the built-in signature server when a saved one is down.
        CoroutineScope(Dispatchers.IO).launch { com.music.musix.data.canvas.ArtistSignatureRepository.refreshServer() }
        // Before anything resolves a track: an addon with `checkValidLossless`
        // is gated on this, and the gate reads "no" until it has looked.
        com.music.musix.playback.audio.LosslessOutput.init(this)
        // Restores a party this device is still a member of, so a process death
        // mid-session is something the rest of the party never sees. The socket
        // and the clock offset are not restored — both are re-established on
        // the next connect, which is the only way to be sure they are current.
        SearchHistory.init(this)
        LastPlayed.init(this)
        BoundedContextPersistence.init(this)
        // Which tracks the listener has reverted to YouTube's own upload. Read
        // by [Song.toMediaItem], so it has to be open before the restart
        // snapshot below is turned back into queue items.
        OriginalVersion.init(this)
        com.music.musix.playback.YouTubeOriginals.init(this)
        // What's already saved to Downloads, so the song menu can say so
        // without a media-store query per row.
        Downloads.init(this)
        // One cache directory can only be opened once per process, and
        // PlaybackService shares this one — so it's opened here, not there.
        AudioCache.init(this)
        // A sideloaded update is just a new APK over the old one, so app data —
        // including whatever the old build left in the image cache — survives
        // it untouched. Wipe that on the first launch of a higher versionCode so
        // a format change between builds can't serve stale bytes.
        //
        // The song cache is deliberately *not* wiped here any more. It is the
        // Cached songs folder and what plays offline, and clearing it on every
        // update is what made the whole folder disappear overnight whenever a
        // new build was installed. A build that really does change its keys or
        // its bytes says so through AudioCache's own cache format instead.
        if (AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)) {
            SingletonImageLoader.get(this).let { loader ->
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
        }
        // The public "apps open right now" count; see Presence.
        com.music.musix.data.presence.AndroidPresence.install(this)
        backgroundInit.join()
    }

    /**
     * Coil's own transport, separate from [Http][com.music.musix.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "Brano/${BuildConfig.VERSION_NAME} (Android; +https://github.com/muralidharbv1/Brano)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            .build()

    /**
     * The launcher's long-press entries — Search, as Spotify has, and Recognize
     * music, as Shazam has. Dynamic rather than a static shortcuts.xml because
     * the dev and prod flavours are different packages, and a static shortcut
     * has to name its package outright. Re-published on every start, which also
     * re-labels them after a language change; a launcher that rate-limits or
     * refuses shortcuts just goes without.
     */
    private fun registerShortcuts() {
        val search = ShortcutInfoCompat.Builder(this, SHORTCUT_SEARCH)
            .setShortLabel(getString(R.string.search))
            .setIcon(IconCompat.createWithResource(this, R.drawable.ic_shortcut_search))
            .setIntent(Intent(MusicLink.ACTION_OPEN_SEARCH, null, this, MainActivity::class.java))
            .setRank(0)
            .build()
        runCatching {
            ShortcutManagerCompat.pushDynamicShortcut(this, search)
        }
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        private const val SHORTCUT_SEARCH = "search"

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }

    /**
     * [name] from the assets as a file, copied once. Written beside and then
     * renamed, so a copy cut short by the process dying is never taken for the
     * whole one.
     */
    private fun unpackAsset(name: String): String {
        val file = java.io.File(filesDir, name)
        val expected = runCatching { assets.openFd(name).use { it.length } }.getOrDefault(-1L)
        if (file.exists() && (expected < 0 || file.length() == expected)) return file.path
        val partial = java.io.File(filesDir, "$name.partial")
        assets.open(name).use { input -> partial.outputStream().use { input.copyTo(it) } }
        partial.renameTo(file)
        return file.path
    }
}
