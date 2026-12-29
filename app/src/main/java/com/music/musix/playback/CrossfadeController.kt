package com.music.musix.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.music.musix.data.settings.AppSettings
import com.music.musix.playback.audio.bitperfect.BitPerfectOutput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Equal-power dual-player crossfade and sleep-timer fade-out controller.
 *
 * Uses two peer ExoPlayers that trade session roles halfway through each blend
 * ([HANDOFF_AT]), keeping constant power (`sin² + cos² = 1`) with no seek or
 * duplicate audio. The ticker coroutine sleeps completely whenever idle and
 * paused, or when crossfade and after-track sleep timer are both off.
 */
@UnstableApi
class CrossfadeController(
    private val scope: CoroutineScope,
    /** The player backing the session right now. Moves at every [onHandoff]. */
    private val active: () -> ExoPlayer,
    /** The idle player, which the next transition will load the incoming track onto. */
    private val standby: () -> ExoPlayer,
    /** Moves the session, listeners, and metadata onto the incoming player at midpoint. */
    private val onHandoff: (outgoing: ExoPlayer, incoming: ExoPlayer) -> Unit,
    /** Announced when [begin] arms the standby player before its first decoded frame. */
    private val onArmIncoming: (MediaItem, String?) -> Unit = { _, _ -> },
    /** Smooth headroom trim applied to both players during overlap. */
    private val onBlendHeadroom: (Float) -> Unit = {},
    /** True while a version swap owns the standby player. */
    private val versionSwapActive: () -> Boolean = { false },
    /** Invoked after [finish] completes cleanup and returns to IDLE. */
    private val onSettled: () -> Unit = {},
) {
    private enum class Phase { IDLE, ARMING, FADING, SLEEP_FADE, BAILING }

    private var phase: Phase = Phase.IDLE
        set(value) {
            if (field != value) {
                field = value
                phaseFlow.value = value
            }
        }

    private val phaseFlow = MutableStateFlow(Phase.IDLE)
    private val playingFlow = MutableStateFlow(false)

    private var outgoing: ExoPlayer? = null
    private var incoming: ExoPlayer? = null
    private var handedOff = false
    private var queuedItemCount = 0
    private var heldAtEnd: ExoPlayer? = null
    private var holdWanted = false
    private var outgoingItemIndex = C.INDEX_UNSET
    private var listeningTo: ExoPlayer? = null
    private var tickerJob: Job? = null

    private var fadeMs = 0L
    private var fadeEndMs = 0L
    private var bailStartedAt = 0L
    private var armDeadline = 0L

    private var sleepFadeMs = 0L
    private var sleepFadeStartPositionMs = 0L
    private var sleepFadeStartGain = 1f

    private var settledAt = 0L
    private var bailFromGain = 0f

    private var plannedTransition: Pair<String, Long>? = null

    fun isTransitioning(): Boolean = phase != Phase.IDLE

    fun applyPlaybackSpeed(speed: Float) {
        if (isTransitioning()) return
        for (player in listOf(active(), standby()).distinct()) {
            player.setPlaybackSpeed(speed)
        }
    }

    fun msSinceTransition(): Long? =
        settledAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }

    fun plannedTransitionFor(mediaId: String): Long? =
        plannedTransition?.takeIf { it.first == mediaId }?.second

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playingFlow.value = isPlaying
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) bail()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
                Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
                -> bail()
            }
        }

        override fun onPlayerError(error: PlaybackException) = bail()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            val held = heldAtEnd ?: return
            if (held !== listeningTo) return
            val into = incoming
            if (phase == Phase.FADING && !handedOff && into != null) {
                handOff(held, into)
                return
            }
            releaseHold()
            if (phase == Phase.ARMING) bail()
            held.play()
        }
    }

    private fun listenTo(target: ExoPlayer) {
        if (listeningTo === target) return
        listeningTo?.removeListener(listener)
        target.addListener(listener)
        listeningTo = target
        playingFlow.value = target.isPlaying
    }

    fun start() {
        val current = active()
        listenTo(current)
        playingFlow.value = current.isPlaying
        tickerJob?.cancel()
        tickerJob = scope.launch {
            combine(
                playingFlow,
                AppSettings.crossfadeSeconds,
                SleepTimer.afterTrack,
                phaseFlow,
            ) { isPlaying, crossfadeSec, sleepAfterTrack, currentPhase ->
                when {
                    currentPhase == Phase.SLEEP_FADE -> isPlaying
                    currentPhase != Phase.IDLE -> true
                    !isPlaying -> false
                    else -> crossfadeSec > 0 || sleepAfterTrack
                }
            }.collectLatest { active ->
                if (!active) {
                    if (phase == Phase.IDLE) {
                        plannedTransition = null
                        releaseHold()
                    }
                    return@collectLatest
                }
                while (isActive) {
                    tick()
                    val delayMs = when (phase) {
                        Phase.IDLE -> IDLE_STEP_MS
                        Phase.ARMING -> ARM_STEP_MS
                        Phase.FADING, Phase.SLEEP_FADE -> FADE_STEP_MS
                        Phase.BAILING -> BAIL_STEP_MS
                    }
                    delay(delayMs)
                }
            }
        }
    }

    fun release() {
        tickerJob?.cancel()
        tickerJob = null
        releaseHold()
        listeningTo?.removeListener(listener)
        listeningTo = null
        active().volume = 1f
        onBlendHeadroom(1f)
    }

    fun onSkipRequested() {
        if (phase != Phase.IDLE) bail()
    }

    private fun tick() {
        if (phase == Phase.FADING || phase == Phase.BAILING) {
            if (handedOff) {
                outgoing?.playWhenReady = incoming?.playWhenReady ?: true
            } else {
                outgoing?.playWhenReady?.let { incoming?.playWhenReady = it }
            }
        }

        when (phase) {
            Phase.IDLE -> considerAutoTransition()
            Phase.ARMING -> driveArming()
            Phase.FADING -> driveFade()
            Phase.SLEEP_FADE -> driveSleepFade()
            Phase.BAILING -> driveBail()
        }
    }

    private fun considerAutoTransition() {
        val player = active()
        if (!player.isPlaying) return
        holdWanted = false
        planAutoTransition(player)
        if (!holdWanted && phase == Phase.IDLE) releaseHold()
    }

    private fun planAutoTransition(player: ExoPlayer) {
        plannedTransition = null
        if (versionSwapActive()) return
        if (BitPerfectOutput.status.value.active) return

        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return

        val remaining = duration - player.currentPosition
        if (SleepTimer.afterTrack.value) {
            val fade = fadeFor(duration).takeIf { it > 0L } ?: SLEEP_DEFAULT_FADE_MS.coerceAtMost(duration / 3)
            if (fade > 0L && remaining <= fade) {
                beginSleepFadeOut(fade)
            }
            return
        }

        if (!player.hasNextMediaItem()) return
        if (player.repeatMode == Player.REPEAT_MODE_ONE) return

        val fade = fadeFor(duration)
        if (fade <= 0L) return

        player.currentMediaItem?.let { plannedTransition = it.mediaId to duration - fade - ARM_LEAD_MS }
        holdAhead(player, duration)
        if (remaining > fade + ARM_LEAD_MS) return

        begin(fade, endMs = duration)
    }

    private fun begin(fade: Long, endMs: Long): Boolean {
        val out = active()
        val into = standby()
        if (out === into) return false
        val nextIndex = out.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return false

        fadeMs = fade
        fadeEndMs = endMs
        armDeadline = SystemClock.elapsedRealtime() + ARM_TIMEOUT_MS
        handedOff = false
        outgoing = out
        incoming = into
        outgoingItemIndex = out.currentMediaItemIndex

        val items = (0 until out.mediaItemCount).map { out.getMediaItemAt(it) }
        queuedItemCount = items.size

        Log.d(TAG, "arm crossfade=${fade}ms end=${endMs}ms at=${out.currentPosition}ms")

        holdAtEnd(out)

        into.skipSilenceEnabled = out.skipSilenceEnabled
        into.repeatMode = out.repeatMode
        into.shuffleModeEnabled = out.shuffleModeEnabled
        into.setPlaybackSpeed(AppSettings.playbackSpeed.value)
        into.volume = 0f
        into.setMediaItems(items, nextIndex, 0L)
        items.getOrNull(nextIndex)?.let { item ->
            val after = into.nextMediaItemIndex
            val afterId = if (after == C.INDEX_UNSET) null else items.getOrNull(after)?.mediaId
            onArmIncoming(item, afterId)
        }
        into.playWhenReady = false
        into.prepare()

        phase = Phase.ARMING
        return true
    }

    private fun holdAtEnd(out: ExoPlayer) {
        if (heldAtEnd === out) return
        val duration = out.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        val left = duration - out.currentPosition
        if (left <= maxReadAheadMs(out)) return
        releaseHold()
        out.pauseAtEndOfMediaItems = true
        heldAtEnd = out
    }

    private fun holdAhead(player: ExoPlayer, duration: Long) {
        val left = duration - player.currentPosition
        val limit = maxReadAheadMs(player)
        if (left > limit + HOLD_AHEAD_MS) return
        holdWanted = true
        if (left > limit) holdAtEnd(player)
    }

    private fun releaseHold() {
        heldAtEnd?.pauseAtEndOfMediaItems = false
        heldAtEnd = null
    }

    private fun maxReadAheadMs(player: ExoPlayer): Long {
        val speed = player.playbackParameters.speed.coerceAtLeast(1f)
        return (MEDIA3_READ_AHEAD_LIMIT_MS * speed).roundToLong() + HOLD_SAFETY_MS
    }

    private fun ranOn(out: ExoPlayer): Boolean =
        handedOff && outgoingItemIndex != C.INDEX_UNSET && out.currentMediaItemIndex != outgoingItemIndex

    private fun driveArming() {
        val out = outgoing ?: return bail()
        val into = incoming ?: return bail()
        if (!stillWorthFading()) return bail()
        if (!out.playWhenReady) return bail()

        val expired = SystemClock.elapsedRealtime() > armDeadline
        val ready = into.playbackState == Player.STATE_READY
        if (expired && !ready) return bail()

        val atFadePoint = fadeEndMs <= 0L || fadeEndMs - out.currentPosition <= fadeMs
        if (!atFadePoint) return
        if (ready) startFade()
    }

    private fun startFade() {
        val into = incoming ?: return bail()
        into.volume = 0f
        into.playWhenReady = true
        phase = Phase.FADING
    }

    private fun handOff(out: ExoPlayer, into: ExoPlayer) {
        if (handedOff) return
        reconcileQueue(out, into)
        listenTo(into)
        handedOff = true
        onHandoff(out, into)

        if (heldAtEnd === out && out.mediaItemCount > out.currentMediaItemIndex + 1) {
            out.removeMediaItems(out.currentMediaItemIndex + 1, out.mediaItemCount)
        }
    }

    private fun reconcileQueue(out: ExoPlayer, into: ExoPlayer) {
        val appended = (queuedItemCount until out.mediaItemCount).map { out.getMediaItemAt(it) }
        if (appended.isEmpty()) return
        into.addMediaItems(appended)
        queuedItemCount = out.mediaItemCount
    }

    private fun driveFade() {
        val out = outgoing ?: return bail()
        val player = incoming ?: return bail()

        val remainingIncoming = player.duration
            .takeIf { it != C.TIME_UNSET && it > 0L }
            ?.coerceAtLeast(0L)
        val incomingCap = remainingIncoming?.div(3) ?: Long.MAX_VALUE
        val span = minOf(fadeMs, incomingCap).coerceAtLeast(1L)
        val elapsed = player.currentPosition.coerceAtLeast(0L).toFloat()
        val incomingProgress = (elapsed / span.toFloat()).coerceIn(0f, 1f)
        val outRemaining = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?.minus(out.currentPosition)
        val endDrivenProgress = outRemaining?.let {
            ((span - it).toFloat() / span).coerceIn(0f, 1f)
        } ?: 0f
        val progress = maxOf(incomingProgress, endDrivenProgress)

        if (!handedOff && player.playbackState == Player.STATE_IDLE) return bail()

        val rise = riseGain(progress)
        val fall = fallGain(progress)
        player.volume = rise
        out.volume = if (ranOn(out)) 0f else fall
        onBlendHeadroom(headroomFor(rise, if (ranOn(out)) 0f else fall))

        if (!handedOff && (progress >= HANDOFF_AT || (outRemaining != null && outRemaining <= HANDOFF_GUARD_MS))) {
            handOff(out, player)
        }

        val done = progress >= 1f || configuredFadeMs() <= 0L
        if (done) {
            handOff(out, player)
            finish()
        }
    }

    private fun beginSleepFadeOut(fade: Long) {
        val out = active()
        sleepFadeMs = fade.coerceAtLeast(1L)
        sleepFadeStartPositionMs = out.currentPosition
        sleepFadeStartGain = out.volume
        outgoing = out
        incoming = null
        handedOff = false
        Log.d(TAG, "sleep timer due: fading out over ${fade}ms")
        phase = Phase.SLEEP_FADE
    }

    private fun driveSleepFade() {
        val out = outgoing ?: return finishSleepFade()
        if (!SleepTimer.afterTrack.value) {
            out.volume = 1f
            outgoing = null
            phase = Phase.IDLE
            return
        }
        val elapsed = (out.currentPosition - sleepFadeStartPositionMs).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / sleepFadeMs).coerceIn(0f, 1f)
        out.volume = sleepFadeStartGain * fallGain(progress)
        val done = progress >= 1f ||
            out.playbackState == Player.STATE_ENDED ||
            out.playbackState == Player.STATE_IDLE
        if (done) finishSleepFade()
    }

    private fun finishSleepFade() {
        outgoing?.pause()
        outgoing?.volume = 1f
        SleepTimer.cancel()
        outgoing = null
        phase = Phase.IDLE
    }

    private fun driveBail() {
        val leaving = leavingOnBail()
        if (leaving == null) {
            finish()
            return
        }
        val progress = (SystemClock.elapsedRealtime() - bailStartedAt).toFloat() / BAIL_MS
        if (progress < 1f) {
            val fall = if (leaving === outgoing && ranOn(leaving)) 0f else bailFromGain * fallGain(progress)
            leaving.volume = fall
            onBlendHeadroom(headroomFor(1f, fall))
            return
        }
        finish()
    }

    private fun bail() {
        if (phase == Phase.IDLE || phase == Phase.BAILING) return
        if (!handedOff && phase != Phase.FADING) {
            finish()
            return
        }
        if (handedOff) incoming?.volume = 1f else outgoing?.volume = 1f
        bailFromGain = leavingOnBail()?.volume ?: 0f
        bailStartedAt = SystemClock.elapsedRealtime()
        phase = Phase.BAILING
    }

    private fun leavingOnBail(): ExoPlayer? = if (handedOff) outgoing else incoming

    private fun finish() {
        val wasTransitioning = phase != Phase.IDLE
        if (phase != Phase.IDLE) {
            settledAt = SystemClock.elapsedRealtime()
        }
        releaseHold()
        onBlendHeadroom(1f)

        if (handedOff) {
            incoming?.let {
                it.volume = 1f
                it.setPlaybackSpeed(AppSettings.playbackSpeed.value)
            }
            outgoing?.let(::retire)
        } else {
            outgoing?.volume = 1f
            incoming?.let(::retire)
        }

        outgoing = null
        incoming = null
        handedOff = false
        outgoingItemIndex = C.INDEX_UNSET
        queuedItemCount = 0
        phase = Phase.IDLE
        if (wasTransitioning) onSettled()
    }

    private fun stillWorthFading(): Boolean =
        configuredFadeMs() > 0L && (outgoing ?: active()).hasNextMediaItem()

    private fun retire(player: ExoPlayer) {
        player.stop()
        player.clearMediaItems()
        player.pauseAtEndOfMediaItems = false
        player.volume = 1f
        player.setPlaybackSpeed(AppSettings.playbackSpeed.value)
    }

    private fun configuredFadeMs(): Long = AppSettings.crossfadeSeconds.value * 1000L

    private fun fadeFor(duration: Long): Long {
        val configured = configuredFadeMs()
        if (duration == C.TIME_UNSET || duration <= 0L) return configured
        return minOf(configured, duration / 3).coerceAtLeast(0L)
    }

    private companion object {
        const val TAG = "MusiXCrossfade"
        const val HANDOFF_AT = 0.5f
        const val BAIL_MS = 120L
        const val ARM_LEAD_MS = 4_000L
        const val MEDIA3_READ_AHEAD_LIMIT_MS = 10_000L
        const val HOLD_SAFETY_MS = 1_000L
        const val HOLD_AHEAD_MS = 3_000L
        const val ARM_TIMEOUT_MS = 12_000L
        const val HANDOFF_GUARD_MS = 400L
        const val SLEEP_DEFAULT_FADE_MS = 4_000L

        const val IDLE_STEP_MS = 250L
        const val ARM_STEP_MS = 40L
        const val FADE_STEP_MS = 30L
        const val BAIL_STEP_MS = 15L

        fun riseGain(progress: Float): Float = sin(progress.coerceIn(0f, 1f) * (PI / 2.0)).toFloat()
        fun fallGain(progress: Float): Float = cos(progress.coerceIn(0f, 1f) * (PI / 2.0)).toFloat()
        fun headroomFor(a: Float, b: Float): Float {
            val sum = (a + b).coerceAtLeast(1f)
            return (1f / sqrt(sum)).coerceAtMost(1f)
        }
    }
}
