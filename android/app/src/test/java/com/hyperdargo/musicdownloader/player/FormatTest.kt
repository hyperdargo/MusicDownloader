package com.hyperdargo.musicdownloader.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatTest {

    @Test fun zeroIsZeroMb() = assertEquals("0 MB", formatBytes(0))

    @Test fun kilobytes() = assertEquals("512 KB", formatBytes(512L * 1024))

    @Test fun smallMegabytesHaveOneDecimal() = assertEquals("4.5 MB", formatBytes((4.5 * 1024 * 1024).toLong()))

    @Test fun largeMegabytesRound() = assertEquals("48 MB", formatBytes(48L * 1024 * 1024))

    @Test fun gigabytes() = assertEquals("1.0 GB", formatBytes(1024L * 1024 * 1024))

    @Test fun negativeIsEmpty() = assertEquals("0 MB", formatBytes(-5))

    @Test fun keysIgnoreCasePunctuationAndExtension() {
        assertEquals("daft punk get lucky", libraryKey("Daft Punk - Get Lucky.mp3"))
        assertEquals("daft punk get lucky", libraryKey("  DAFT   PUNK — get lucky  "))
    }

    @Test fun artistAndTitleAreBothMatchingKeys() {
        val keys = libraryKeys("Get Lucky", "Daft Punk")
        assertEquals(setOf("get lucky", "daft punk get lucky"), keys)
        assertEquals(setOf("get lucky"), libraryKeys("Get Lucky", ""))
    }

    @Test fun failedFileSkipsForwardOrStopsAtTheEnd() {
        assertEquals(1, nextPlayableIndex(0, 2))
        assertEquals(2, nextPlayableIndex(1, 3))
        assertNull(nextPlayableIndex(2, 3))   // last song: stop on the error
        assertNull(nextPlayableIndex(0, 1))   // only song: stop on the error
        assertNull(nextPlayableIndex(-1, 3))  // no current item
    }
}
