package com.hyperdargo.musicdownloader.player

/**
 * Counts consecutive unplayable tracks so a queue of broken files stops after one
 * pass instead of looping forever — with repeat-all the "next" item wraps around.
 */
internal class PlaybackFailureGuard {

    private var consecutive = 0

    /** A track played successfully, so the next failure starts a new count. */
    fun reset() {
        consecutive = 0
    }

    /**
     * Records one failed track. Returns true when every item in the queue has failed,
     * i.e. when playback should stop and show the error instead of skipping again.
     */
    fun record(queueSize: Int): Boolean {
        consecutive++
        return consecutive >= queueSize.coerceAtLeast(1)
    }
}
