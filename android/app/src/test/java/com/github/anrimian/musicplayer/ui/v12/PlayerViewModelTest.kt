package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.BrowserLocation
import com.github.anrimian.musicplayer.core.library.LibrarySort
import com.github.anrimian.musicplayer.core.library.ResolveResumePoint
import com.github.anrimian.musicplayer.core.library.Work
import com.github.anrimian.musicplayer.core.subtitles.SubtitleMode
import com.github.anrimian.musicplayer.data.listening.BackupMatches
import com.github.anrimian.musicplayer.data.listening.backupMetadata
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PlayerViewModelTest {
    private val audio = AudioTrack("17", "Track", "Artist", 9500L, fileName = "01.wav",
        folder = "/storage/emulated/0/Album", size = 6300L)
    private val first = NativeQueueEntry("40", audio)
    private val duplicate = NativeQueueEntry("41", audio)

    @Test fun queueSelectionFollowsEntryIdentityAcrossReorders() {
        val player = PlayerViewModel(ResolveResumePoint { null })
        player.queue(listOf(first,duplicate), duplicate.itemId)
        assertEquals(1, player.transport.value.index)
        player.queue(listOf(duplicate,first), duplicate.itemId)
        assertEquals(0, player.transport.value.index)
        player.select("deleted")
        assertNull(player.transport.value.current)
        assertEquals(0L, player.transport.value.duration)
    }

    @Test fun aDragThatReversesDirectionCommitsTheFinalSlot() {
        val third = NativeQueueEntry("42",audio)
        val fourth = NativeQueueEntry("43",audio)
        val entries = listOf(first,duplicate,third,fourth)
        val drag = QueueReorder(entries,duplicate.itemId).over(fourth.itemId).over(fourth.itemId)
        assertEquals(listOf(first,third,duplicate,fourth),drag.order)
        assertEquals(third.itemId,drag.targetOnDrop(entries))
        assertNull(drag.over(third.itemId).targetOnDrop(entries))
        assertNull(drag.targetOnDrop(entries.drop(1)))
    }

    @Test fun ticksOnlyChangeTheVisibleClock() {
        val player = PlayerViewModel(ResolveResumePoint { null })
        player.queue(listOf(first),first.itemId)
        player.playback(true,false)
        val ui = player.state.value
        val transport = player.transport.value
        player.position(3200)
        assertEquals(3200L,player.position.value)
        assertSame(ui,player.state.value)
        assertSame(transport,player.transport.value)
        player.position(-150)
        assertEquals(0L,player.position.value)
    }

    @Test fun preferencesAndLibraryUpdatesPreserveEachOther() {
        val player = PlayerViewModel(ResolveResumePoint { null })
        player.library { it.copy(favorites=setOf("17"),browser=BrowserLocation(true,"/A")) }
        player.update { it.copy(prefs=it.prefs.copy(ruby=false)) }
        player.library { it.copy(loading=false,error="") }
        assertEquals(setOf("17"),player.state.value.library.favorites)
        assertEquals(BrowserLocation(true,"/A"),player.state.value.library.browser)
        assertFalse(player.state.value.prefs.ruby)
        assertEquals(SubtitleMode.JAPANESE,player.state.value.prefs.language)
    }

    @Test fun folderResumeStartsAtPlayerAndBackReturnsToFolder() {
        val nav = PlayerNavigation.start(external=true,folder=true,restore=true)
        assertEquals(Page.Player,nav.current.page)
        assertEquals(Page.External,nav.pop().current.page)
        val incoming = PlayerNavigation.start(external=true,folder=false,restore=false)
        assertEquals(listOf(Destination(Page.Player)),incoming.stack)
    }

    @Test fun activityRecreationKeepsExistingNavigationAndPopStopsAtRoot() {
        val player = PlayerViewModel(ResolveResumePoint { null })
        val root = PlayerNavigation.start(false,false,false)
        player.restoreNavigation(root)
        player.go(Destination(Page.Works))
        player.go(Destination(Page.Work, "/Music/Drama"))
        player.restoreNavigation(root)
        assertEquals(Destination(Page.Work,"/Music/Drama"),player.navigation.value.current)
        assertTrue(player.pop())
        assertEquals(Page.Works,player.navigation.value.current.page)
        assertTrue(player.pop())
        assertFalse(player.pop())
    }

    @Test fun searchBackRestoresSubtitleSheetAndHitReturnsDirectlyToLyrics() {
        val nav = PlayerNavigation.start(false,false,false).push(Destination(Page.Player))
        val sheet = nav.push(Destination(Page.Track))
        assertEquals(nav.current,sheet.base)
        val search = sheet.push(Destination(Page.LyricSearch,"17"))
        assertEquals(Page.Track, search.beforeBase)
        assertEquals(sheet,search.pop())
        assertEquals(nav,search.lyrics())
        assertEquals(sheet,sheet.push(Destination(Page.Track)))
    }

    @Test fun searchOpenedFromLyricsKeepsItsBackTargetEvenWithASheetOnTop() {
        val player = PlayerNavigation.start(external = true, folder = false, restore = false)
        assertNull(player.beforeBase)
        val search = player.push(Destination(Page.LyricSearch, "17"))
        assertEquals(Page.Player, search.beforeBase)
        assertEquals(Page.Player, search.push(Destination(Page.Display)).beforeBase)
        assertEquals(player, search.pop())
    }

    @Test fun typedTrackStillMatchesLegacyBackupIdentity() {
        val row = audio.backupMetadata()
        val old = org.json.JSONObject("""{"format":"DLSound/1","tracks":{"old":{"identity":"[\"01.wav\",6300,9500]","path":"/storage/emulated/0/Album/01.wav"}}}""")
        val match = BackupMatches(old,mapOf(17L to row),emptyMap()).tracks.single()
        assertEquals(17L,match.resolved?.id)
    }

    @Test fun keepScreenOnRequiresEveryConditionAcrossAllRoutesAndTabs() {
        for (page in Page.entries) for (tab in PlayerTab.entries)
            for (enabled in listOf(false, true)) for (playing in listOf(false, true)) for (resumed in listOf(false, true)) {
                val allowed = enabled && playing && resumed && page == Page.Player && tab == PlayerTab.Lyrics
                assertEquals(allowed, keepLyricsScreenOn(enabled, page, tab, playing, resumed))
            }
    }

    @Test fun keepScreenOnRoundTripsAndOldBackupsPreserveTheLocalValue() {
        val old = org.json.JSONObject()
        assertFalse(PlayerPreferences().keepScreenOn)
        for (value in listOf(false, true)) {
            val settings = PlayerPreferences(keepScreenOn = value).backup()
            assertEquals(value, settings.get("keepScreenOn"))
            assertEquals(value, settings.restoredKeepScreenOn(!value))
            assertEquals(value, old.restoredKeepScreenOn(value))
        }
    }

    @Test fun customSleepDurationAcceptsOnlyWholeMinutesInRange() {
        for (n in listOf(1L, 45L, 240L)) assertEquals(n, customSleepMinutes(n.toString()))
        for (invalid in listOf("", "0", "-1", "241", "1.5", "+4", "abc", "12 3", "9".repeat(30)))
            assertNull(customSleepMinutes(invalid), invalid)
    }

    @Test fun preferenceBackupKeepsExistingKeysAndScalarTypes() {
        val prefs = PlayerPreferences().copy(language=SubtitleMode.BILINGUAL, depth=false, repeat=PlaybackRepeat.One, librarySort=LibrarySort.ArtistDesc)
        val stored = prefs.backup()
        assertEquals(setOf("layoutMode","theme","language","ruby","font","rubyScale","depth","keepScreenOn","librarySort","speed","repeat","shuffle"),
            stored.keys().asSequence().toSet())
        assertEquals("both",stored.getString("language"))
        assertEquals("one",stored.getString("repeat"))
        assertTrue(stored.get("ruby") is Boolean)
        assertTrue(stored.get("font") is Number)
        assertEquals(.42,stored.getDouble("rubyScale"),.0001)
        assertFalse(stored.getBoolean("depth"))
    }
    @Test fun playerAndWorkReuseTheirOriginalDestinations() {
        val home = PlayerNavigation.start(false, false, false)
        val work = Destination(Page.Work, "one")
        val player = Destination(Page.Player)
        val detail = home.push(work)
        val playing = detail.push(player)
        assertEquals(detail, playing.push(work))
        assertEquals(home, playing.push(work).pop())
        assertEquals(playing, playing.push(Destination(Page.Work, "two")).push(player))
        assertEquals(playing, playing.push(Destination(Page.LyricSearch, "7")).lyrics())
    }

}
