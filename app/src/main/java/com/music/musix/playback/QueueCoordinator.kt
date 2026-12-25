package com.music.musix.playback

import androidx.media3.common.Player
import com.music.musix.data.model.QueueTier
import com.music.musix.data.model.Song

/**
 * The tier of the queue row at [index]. The functions below take this as a
 * parameter so unit tests can supply tiers directly — on the JVM the metadata
 * bundle a MediaItem carries its tier in is a stub that stores nothing.
 */
private fun Player.queueTierAt(index: Int): QueueTier = getMediaItemAt(index).queueTier

/**
 * Headless orchestrator for two-tier Spotify-style queue operations.
 *
 * Owns timeline construction, tier assignment, deterministic queue identity assignment,
 * and user-queue pruning invariants. The list rules themselves live in [QueueTimeline],
 * which the desktop runs too, so both build the same queue from the same tap; this
 * applies them to a [Player].
 */
object QueueCoordinator {

    /**
     * The current track and the last song added by "Play next" in one run of
     * picks. While the track stays the same and that song is still queued, the
     * next "Play next" lands after it, so picking A then B then C plays A, B, C
     * instead of C, B, A. A track change or a removed anchor starts a new run.
     */
    private var playNextRunTrack: String? = null
    private var playNextRunAnchor: String? = null

    private fun Song.playNextKey(): String = queueEntryId ?: "video:$videoId"

    private fun playNextAnchorAfter(timeline: List<Song>, currentIndex: Int): String? {
        val current = timeline.getOrNull(currentIndex) ?: return null
        if (playNextRunTrack != current.playNextKey()) return null
        val anchor = playNextRunAnchor ?: return null
        val start = (currentIndex + 1).coerceIn(0, timeline.size)
        val stillQueued = (start until timeline.size).any {
            timeline[it].queueEntryId == anchor && timeline[it].queueTier == QueueTier.USER_QUEUE
        }
        return anchor.takeIf { stillQueued }
    }

    /** Remembers the last song of a "Play next" pick for the current track. */
    fun rememberPlayNext(timeline: List<Song>, currentIndex: Int, added: List<Song>) {
        val current = timeline.getOrNull(currentIndex) ?: return
        val last = added.lastOrNull() ?: return
        playNextRunTrack = current.playNextKey()
        playNextRunAnchor = last.queueEntryId
    }

    /** Clears the "Play next" run so the next pick starts at the head of Next in queue. */
    fun resetPlayNextRun() {
        playNextRunTrack = null
        playNextRunAnchor = null
    }

    /** @see QueueTimeline.asQueueEntry */
    fun Song.asQueueEntry(tier: QueueTier): Song = with(QueueTimeline) { asQueueEntry(tier) }

    /** @see QueueTimeline.buildContextQueue */
    fun buildContextQueue(
        currentTimeline: List<Song>,
        currentIndex: Int,
        newContextSongs: List<Song>,
        selectedIndex: Int,
        contextSource: QueueSource,
    ): ContextQueueResult = QueueTimeline.buildContextQueue(
        currentTimeline, currentIndex, newContextSongs, selectedIndex, contextSource,
    )

    /** @see QueueTimeline.buildOneOffQueue */
    fun buildOneOffQueue(
        currentTimeline: List<Song>,
        currentIndex: Int,
        tappedSong: Song,
        source: QueueSource,
    ): List<Song> = QueueTimeline.buildOneOffQueue(currentTimeline, currentIndex, tappedSong, source)

    /** @see QueueTimeline.findUserQueueInsertionIndex */
    fun findUserQueueInsertionIndex(
        timeline: List<Song>,
        currentIndex: Int,
        isNext: Boolean,
    ): Int = QueueTimeline.findUserQueueInsertionIndex(
        timeline,
        currentIndex,
        isNext,
        afterEntryId = if (isNext) playNextAnchorAfter(timeline, currentIndex) else null,
    )

    /** Where a queue-screen swipe moves a row; Play next follows the current pick run. */
    fun userQueueTarget(
        timeline: List<Song>,
        currentIndex: Int,
        from: Int,
        playNext: Boolean,
    ): Int? = QueueEdits.userQueueTarget(
        timeline,
        currentIndex,
        from,
        playNext,
        afterEntryId = if (playNext) playNextAnchorAfter(timeline, currentIndex) else null,
    )

    /**
     * Clears only the upcoming USER_QUEUE items from the player's timeline.
     *
     * Invariant: CONTEXT and AUTOPLAY tracks are completely untouched.
     */
    fun clearUserQueue(player: Player, tierAt: (Int) -> QueueTier = player::queueTierAt) {
        val currentIndex = player.currentMediaItemIndex
        val count = player.mediaItemCount
        if (count == 0) return

        val userQueueIndices = mutableListOf<Int>()
        for (i in (currentIndex + 1) until count) {
            if (tierAt(i) == QueueTier.USER_QUEUE) {
                userQueueIndices.add(i)
            }
        }

        // Remove in reverse order to preserve preceding indices during removal
        for (i in userQueueIndices.asReversed()) {
            player.removeMediaItem(i)
        }
    }

    /**
     * Prunes played USER_QUEUE items once playback has transitioned into CONTEXT.
     *
     * Invariant: Once an item leaves the USER_QUEUE block and enters CONTEXT, all preceding
     * consumed USER_QUEUE entries are safely removed so that Media3's native REPEAT_MODE_ALL
     * will only cycle through CONTEXT items.
     */
    fun consumePlayedUserQueue(player: Player, tierAt: (Int) -> QueueTier = player::queueTierAt) {
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex <= 0) return

        if (player.currentMediaItem == null) return
        if (tierAt(currentIndex) != QueueTier.CONTEXT) return

        val playedIndices = mutableListOf<Int>()
        for (i in 0 until currentIndex) {
            if (tierAt(i) == QueueTier.USER_QUEUE) {
                playedIndices.add(i)
            }
        }

        for (i in playedIndices.asReversed()) {
            player.removeMediaItem(i)
        }
    }

    /** @see QueueTimeline.buildJumpQueue */
    fun buildJumpQueue(
        currentTimeline: List<Song>,
        currentIndex: Int,
        targetIndex: Int,
    ): List<Song>? = QueueTimeline.buildJumpQueue(currentTimeline, currentIndex, targetIndex)

    /**
     * Executes a semantic queue jump on [player], preserving history up to [Player.getCurrentMediaItemIndex]
     * and avoiding unintended reshuffling.
     */
    fun jumpToQueueItem(
        player: Player,
        targetIndex: Int,
        cachedTimeline: List<Song>? = null,
        tierAt: (Int) -> QueueTier = player::queueTierAt,
        positionMs: Long = 0L,
        play: Boolean = true,
    ) {
        val currentIndex = player.currentMediaItemIndex
        val count = player.mediaItemCount
        if (targetIndex !in 0 until count) return

        val tiers = cachedTimeline?.takeIf { it.size == count }?.map { it.queueTier }
            ?: (0 until count).map { tierAt(it) }
        val plan = QueueTimeline.computeJumpOrder(tiers, currentIndex, targetIndex) ?: return

        if (plan.isPureSeek) {
            player.seekTo(plan.newTargetIndex, positionMs)
            if (play) player.play()
            return
        }

        val existingItems = (0 until count).map { player.getMediaItemAt(it) }
        val newItems = plan.newOrderIndices.map { idx ->
            val item = existingItems[idx]
            if (idx == targetIndex && plan.promoteTargetToContext) {
                QueueShuffle.withQueueMetadata(item, newTier = QueueTier.CONTEXT)
            } else {
                item
            }
        }

        // Every plan keeps 0..current as it stands, so only the tail is
        // edited in place. Must run on the session's own player: items read
        // back through a MediaController have lost their playback URI and are
        // rebuilt by the session's resolver, which drops the bounded-window
        // metadata (canonical index, repeat cycle) along with it.
        val historyKept = plan.newOrderIndices.take(currentIndex + 1) == (0..currentIndex).toList()
        if (historyKept) {
            QueueShuffle.replaceChanged(player, currentIndex + 1, count, newItems.drop(currentIndex + 1))
            player.seekTo(plan.newTargetIndex, positionMs)
        } else {
            player.setMediaItems(newItems, plan.newTargetIndex, positionMs)
        }
        if (runCatching { player.playbackState }.getOrNull() == Player.STATE_IDLE) {
            player.prepare()
        }
        if (play) player.play()
    }
}
