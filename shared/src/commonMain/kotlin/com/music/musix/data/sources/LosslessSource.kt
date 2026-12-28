package com.music.musix.data.sources

import com.music.musix.data.TrackLog
import com.music.musix.data.model.Song
import com.music.musix.data.sources.lossless.LosslessProvider
import com.music.musix.data.sources.lossless.VerificationRequired
import com.music.musix.platform.currentTimeMillis

/**
 * The built-in Tidal or Qobuz source. Silent — no search, no stream, no background
 * polling or reminders — until enabled and verified on the Sources screen.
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
         * The switch is the only control: turning it on verifies afresh (dropping any
         * old session first), turning it off drops the session.
         */
        fun toggled(on: Boolean, provider: LosslessProvider): LosslessProvider? {
            provider.session.forget()
            return provider.takeIf { on }
        }

        fun kindOf(provider: LosslessProvider): SourceKind =
            if (provider == LosslessProvider.Qobuz) SourceKind.QOBUZ else SourceKind.TIDAL
    }
}
