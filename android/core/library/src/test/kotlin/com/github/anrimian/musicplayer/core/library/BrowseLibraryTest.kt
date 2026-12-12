package com.github.anrimian.musicplayer.core.library

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BrowseLibraryTest {
    private val first = AudioTrack("1", "雨", "Aya", 200, folder = "Music/A", fileName = "01.flac")
    private val second = AudioTrack("2", "海", "Rin", 300, folder = "Music/A/SE", fileName = "02.wav")
    private val third = AudioTrack("3", "夜", "Aya", 100, folder = "Music/AB", fileName = "03.wav")
    private val list = PlayerPlaylist("5", "For Sleep", listOf("1", "42", "2", "1"), listOf("61", "62", "63", "64"))
    private val browse = BrowseLibrary(LibraryCatalog(listOf(first, second, third)), listOf(list), setOf("2"))

    @Test fun treeSearchDescendsWithoutLeakingSimilarDirectoryNames() {
        val page = browse(BrowseRequest(LibraryView.TREE, "/Music/A"))
        assertEquals(listOf(first), page.tracks)
        assertEquals(listOf("/Music/A/SE"), page.collections.map { it.key })
        assertEquals(listOf(second), browse(BrowseRequest(LibraryView.TREE, "/Music/A", ".WAV")).tracks)
        assertEquals(listOf(second, third), browse(BrowseRequest(LibraryView.FOLDERS, search = "wav")).tracks)
    }

    @Test fun playlistSearchRespectsContextAndPreservesDuplicateIdentity() {
        val root = BrowseRequest(LibraryView.PLAYLISTS, search = "sleep")
        assertEquals(listOf("5"), browse(root).collections.map { it.key })
        val songs = browse(root.copy(location = "5", search = "aya", order = LibrarySort.TitleDesc))
        assertEquals(listOf(first, first), songs.tracks)
        assertEquals(listOf("61", "64"), songs.entryIds)
    }

    @Test fun missingFileDoesNotShiftPlaylistEntriesOrSortManualLists() {
        val tracks = browse(BrowseRequest(LibraryView.PLAYLISTS, "5", order = LibrarySort.DurationDesc))
        assertEquals(listOf(first, second, first), tracks.tracks)
        assertEquals(listOf("61", "63", "64"), tracks.entryIds)
        assertEquals(listOf(second), browse(BrowseRequest(LibraryView.PLAYLISTS, BrowseLibrary.FAVORITES)).tracks)
    }

    @Test fun locationSearchStaysInTheChosenCollection() {
        assertEquals(listOf(first), browse(BrowseRequest(LibraryView.FOLDERS, "Music/A", "Aya")).tracks)
        assertEquals(listOf(third, first), browse(BrowseRequest(LibraryView.ARTISTS, "Aya", order = LibrarySort.DurationAsc)).tracks)
        assertTrue(browse(BrowseRequest(LibraryView.PLAYLISTS, "999")).tracks.isEmpty())
    }
    @Test fun mediaStoreAndDocumentIdsShareOneFavorite() {
        val doc = first.copy(id = "21", voiceWork = "/Music/A")
        val catalog = LibraryCatalog(listOf(doc, second), listOf(doc, first, second))
        val before = setOf("1", "21", "2")
        assertEquals("21", catalog.visibleId("1"))
        assertEquals(setOf("21", "2"), catalog.visibleFavorites(before))
        assertEquals(setOf("2"), catalog.toggleFavorite(before, doc.id))
        assertEquals(setOf("2"), catalog.toggleFavorite(before, first.id))
        assertEquals(setOf("21"), catalog.toggleFavorite(emptySet(), first.id))
        val browser = BrowseLibrary(catalog, emptyList(), before)
        assertEquals(2, browser(BrowseRequest(LibraryView.PLAYLISTS)).collections.single().count)
        assertEquals(listOf(doc, second), browser(BrowseRequest(LibraryView.PLAYLISTS, BrowseLibrary.FAVORITES)).tracks)
    }
}
