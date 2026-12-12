package com.github.anrimian.musicplayer.data.listening

import com.github.anrimian.musicplayer.data.database.dao.compositions.LibraryPlaylistRow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CatalogPlaylistTest {
    @Test fun emptyPlaylistSurvivesAndEachPlayableTrackKeepsItsOwnEntryId() {
        val lists = listOf(
            LibraryPlaylistRow(1, "Empty", null, null),
            LibraryPlaylistRow(2, "Study", 100, 8),
            LibraryPlaylistRow(2, "Study", null, 9),
            LibraryPlaylistRow(2, "Study", 101, null),
            LibraryPlaylistRow(2, "Study", 100, 11)
        ).toPlayerPlaylists()
        assertEquals(listOf("Empty", "Study"), lists.map { it.name })
        assertEquals(emptyList<String>(), lists.first().trackIds)
        assertEquals(listOf("100", "100"), lists.last().trackIds)
        assertEquals(listOf("8", "11"), lists.last().entryIds)
    }
}
