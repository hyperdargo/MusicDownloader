package com.hyperdargo.musicdownloader.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalLibraryTest {

    @Test fun rootRelativePathHasNoFolder() =
        assertNull(LocalLibrary.folderOf("Music/MusicDownloader/"))

    @Test fun relativePathSubfolder() =
        assertEquals("Chill Mix", LocalLibrary.folderOf("Music/MusicDownloader/Chill Mix/"))

    @Test fun legacyDataPathInRoot() =
        assertNull(LocalLibrary.folderOf("/storage/emulated/0/Music/MusicDownloader/song.mp3"))

    @Test fun legacyDataPathInSubfolder() =
        assertEquals("Album", LocalLibrary.folderOf("/storage/emulated/0/Music/MusicDownloader/Album/song.mp3"))

    @Test fun unrelatedPath() =
        assertNull(LocalLibrary.folderOf("Music/Other/"))

    @Test fun unknownArtistIsBlank() =
        assertEquals("", LocalLibrary.cleanArtist("<unknown>"))

    @Test fun realArtistKept() =
        assertEquals("Daft Punk", LocalLibrary.cleanArtist("Daft Punk"))

    @Test fun nullArtistIsBlank() =
        assertEquals("", LocalLibrary.cleanArtist(null))
}
