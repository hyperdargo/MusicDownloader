package com.hyperdargo.musicdownloader.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPrefsTest {

    @Test fun roundTripKeepsOrderAndFields() {
        val queue = listOf(
            SavedTrack("1", "Get Lucky", "Daft Punk"),
            SavedTrack("2", "Instant Crush", ""),
        )
        assertEquals(queue, QueueCodec.decode(QueueCodec.encode(queue)))
    }

    @Test fun tabsNewlinesAndBackslashesSurvive() {
        val queue = listOf(SavedTrack("42", "Tab\there\nand\na \\ backslash", "Art\\ist\t"))
        val decoded = QueueCodec.decode(QueueCodec.encode(queue))
        assertEquals(queue, decoded)
        assertEquals(1, decoded.size)
    }

    @Test fun blankInputIsAnEmptyQueue() {
        assertTrue(QueueCodec.decode(null).isEmpty())
        assertTrue(QueueCodec.decode("").isEmpty())
        assertTrue(QueueCodec.decode("\n\n").isEmpty())
    }

    @Test fun linesWithoutAnIdAreDropped() {
        val raw = "\t\t\n7\tSong\tArtist\n\n\n"
        assertEquals(listOf(SavedTrack("7", "Song", "Artist")), QueueCodec.decode(raw))
    }

    @Test fun corruptEscapesDoNotCrash() {
        assertEquals(listOf(SavedTrack("9", "a\\", "b")), QueueCodec.decode("9\ta\\\\\tb"))
    }
}
