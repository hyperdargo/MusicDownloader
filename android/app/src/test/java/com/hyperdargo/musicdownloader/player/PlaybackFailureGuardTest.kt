package com.hyperdargo.musicdownloader.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackFailureGuardTest {

    @Test fun singleBrokenFileStopsImmediately() {
        assertTrue(PlaybackFailureGuard().record(queueSize = 1))
    }

    @Test fun skipsUntilEverySongHasFailed() {
        val guard = PlaybackFailureGuard()
        assertFalse(guard.record(3))
        assertFalse(guard.record(3))
        assertTrue(guard.record(3))
    }

    @Test fun playingSomethingResetsTheCount() {
        val guard = PlaybackFailureGuard()
        guard.record(2)
        guard.reset()
        assertFalse(guard.record(2))
        assertTrue(guard.record(2))
    }

    @Test fun emptyQueueStillStops() {
        assertTrue(PlaybackFailureGuard().record(queueSize = 0))
    }
}
