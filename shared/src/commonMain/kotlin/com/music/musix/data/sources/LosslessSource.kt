package com.music.musix.data.sources

import com.music.musix.data.TrackLog
import com.music.musix.data.model.Song
import com.music.musix.data.sources.lossless.LosslessProvider
import com.music.musix.data.sources.lossless.VerificationRequired
import com.music.musix.platform.currentTimeMillis
import kotlinx.coroutines.CoroutineScope
import com.music.musix.data.settings.AppSettings
import com.music.musix.data.settings.AudioQuality
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

/**
 * The built-in Tidal or Qobuz source. Silent — no search, no stream — until the listener has
 * passed the broker's one-time check from the sources screen, so an unverified source costs the
 * resolver nothing.
 */
class LosslessSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    val provider: LosslessProvider = providerFor(config.kind)

    override val configId: String get() = config.id
    override val kind: SourceKind get() = config.kind
    override val displayName: String get() = config.label.ifBlank { kind.label }

    override suspend fun health(): SourceHealth =
        if (provider.session.verified.value) SourceHealth.Ok("Verified") else SourceHealth.Rejected("Verifies when turned on")

    override suspend fun search(query: String, limit: Int, waitForAll: Boolean, request: StreamRequest?): List<Song> {
        if (!provider.session.verified.value) {
            warnUnverified("search")
            return emptyList()
        }
        return provider.search(query, limit).map { track ->
            Song(
                videoId = SourceRegistry.trackKey(config.id, track.id),
                title = track.title,
                artist = track.artist.ifBlank { "Unknown Artist" },
                albumName = track.album,
                thumbnailUrl = track.coverUrl,
                durationText = track.durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
                sourceQuality = "LOSSLESS",
                isExplicit = track.explicit,
            )
        }
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        if (!provider.session.verified.value) {
            warnUnverified("stream")
            return null
        }
        val stream = try {
            provider.stream(trackId)
        } catch (e: VerificationRequired) {
            TrackLog.w(TAG, "${provider.label}: verification expired; verify again on the Sources screen")
            return null
        } ?: return null
        if (stream.transport != null && !SourceRegistry.host.acceptTransport(stream.url, stream.transport)) return null
        TrackLog.d(TAG, "  ✓ ${provider.label} ${stream.format.summary} ${stream.url.take(96)}")
        return SourceStream(url = stream.url, format = stream.format)
    }

    /**
     * Says once a minute why an enabled source answered nothing.
     *
     * A source that is on in the list but holds no working session is silent
     * by design — it costs the resolver nothing — and that silence is
     * indistinguishable in a log from a catalogue that does not have the song.
     * Turned-on-and-useless was exactly the state that read as "the upgrade
     * fails and YouTube plays" with nothing to see.
     */
    private fun warnUnverified(where: String) {
        val now = currentTimeMillis()
        val last = warnedAt[provider.id] ?: 0L
        if (now - last < WARN_EVERY_MS) return
        warnedAt[provider.id] = now
        TrackLog.w(
            TAG,
            "${provider.label}: no verified session; $where skipped. " +
                "Turn it off and on again on the Sources screen to verify.",
        )
    }

    companion object {
        private const val TAG = "MusiX"
        private const val WARN_EVERY_MS = 60_000L
        private val warnedAt = mutableMapOf<String, Long>()

        fun providerFor(kind: SourceKind): LosslessProvider = when (kind) {
            SourceKind.QOBUZ -> LosslessProvider.Qobuz
            else -> LosslessProvider.Tidal
        }

        /**
         * The switch is the only control, on every platform: turning it on always verifies afresh (the old session
         * is dropped first), turning it off drops the session. Returns the provider to verify, or null.
         */
        fun toggled(on: Boolean, provider: LosslessProvider): LosslessProvider? {
            provider.session.forget()
            return provider.takeIf { on }
        }

        /** [provider]'s session losses, starting with one already standing when collection begins. */
        fun lossesOf(provider: LosslessProvider): Flow<Unit> =
            provider.session.lost.onSubscription { if (provider.session.expired.value) emit(Unit) }

        fun kindOf(provider: LosslessProvider): SourceKind =
            if (provider == LosslessProvider.Qobuz) SourceKind.QOBUZ else SourceKind.TIDAL

        /** Whether lossless is in use on the phones: the quality for the connection in hand asks for it. */
        val losslessInUse: Flow<Boolean> = combine(
            AppSettings.audioQualityWifi, AppSettings.audioQualityCellular,
            AppSettings.meteredConnection,
        ) { _, _, _ -> AppSettings.effectiveAudioQuality == AudioQuality.LOSSLESS }

        /** Switches every [provider] row off in [SourceRegistry]; true when one was on. */
        private fun switchOffInRegistry(provider: LosslessProvider): Boolean {
            val on = SourceRegistry.configs.value.filter { it.kind == kindOf(provider) && it.enabled }
            on.forEach { SourceRegistry.setEnabled(it.id, false) }
            return on.isNotEmpty()
        }

        /** How often a held session's end date is compared with the clock. */
        const val CHECK_EVERY_MS = 5 * 60_000L

        /**
         * A lost session ([com.music.musix.data.sources.lossless.ZarzSession.lost]) switches its source off at once,
         * so the switch and its status are never wrong, whatever the quality. The notice ([notify], once) waits
         * until lossless is in use ([inUse]): on a capped quality the user is told when they come back to it, not
         * about a source they are not listening to; dropped if they verify again first. A session is also
         * compared with the clock every [CHECK_EVERY_MS], since a capped quality makes no request that would find
         * it expired. Call once at startup, after the sources are loaded; desktop passes its own switch and quality.
         */
        fun watchExpiry(
            scope: CoroutineScope,
            inUse: Flow<Boolean> = losslessInUse,
            switchOff: (LosslessProvider) -> Boolean = ::switchOffInRegistry,
            notify: suspend (LosslessProvider) -> Unit,
        ) {
            LosslessProvider.all.forEach { provider ->
                val owed = MutableStateFlow(false)
                scope.launch { lossesOf(provider).collect { if (switchOff(provider)) owed.value = true } }
                // Belt and braces for the report above, which fires once: a session already gone
                // before this run (cleared in an earlier one, the switch left on) is never reported
                // again, and the row sat "on" with nothing behind it.
                //
                // Asked once, here, and not collected: `verified` also drops for a moment when the
                // switch is turned on, because [toggled] forgets the old session first. A collector
                // read that as a loss and switched the row straight back off, so a source turned on
                // and verified in the same breath spent the rest of the session off — the state the
                // lossless bug looked like from the outside. A real loss is still the `lost`
                // collector's to report, which it does with the notice.
                // Only a session that ran out is switched off here. One that was
                // never verified (the switch left on across an install, the store
                // read late) is left alone: it costs nothing while it has no
                // session, and switching it off at launch is what made a source
                // the listener had turned on look broken with nothing to see.
                if (!provider.session.verified.value && provider.session.expired.value) switchOff(provider)
                TrackLog.d(
                    TAG,
                    "${provider.label}: session verified=${provider.session.verified.value} " +
                        "expired=${provider.session.expired.value} until=${provider.session.expiresAtMs.value}",
                )
                scope.launch {
                    while (true) {
                        provider.session.renewOrCheck()
                        delay(CHECK_EVERY_MS)
                    }
                }
                scope.launch {
                    combine(owed, inUse) { due, wanted -> due && wanted }.distinctUntilChanged().collect { due ->
                        if (!due) return@collect
                        owed.value = false
                        if (provider.session.expired.value) notify(provider)
                    }
                }
            }
        }
    }
}
