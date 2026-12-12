package com.github.anrimian.musicplayer.core.library

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BookshelfTest {
    private val root = "/storage/emulated/0/Music/[Circle] 夜行 (CV.橘、青木、青木) [RJ123456]"
    private fun track(id: String, edition: String, number: Int, work: String = root) =
        AudioTrack(id, "第 $number 轨", "", 9000, fileName = "$number.wav",
            folder = "$work/$edition", trackNumber = number, voiceWork = work)
    private val wav = track("1", "WAV", 1)
    private val mp3 = track("2", "MP3", 1)
    private val end = track("3", "WAV", 2)
    private val catalog = LibraryCatalog(listOf(end, mp3, wav))
    private val shelf = Bookshelf.build(catalog, emptyList())

    @Test fun resumeUsesTheActualEditionAndRestoresTheWholeQueue() {
        val plan = requireNotNull(shelf.resume(WorkPosition("3", 5543)))
        assertEquals("WAV", plan.edition)
        assertEquals(listOf(wav, end), plan.queue)
        assertEquals(1, plan.index)
        assertEquals(5543L, plan.positionMs)
        assertEquals(listOf(mp3), shelf.resume(WorkPosition("2", 150))?.queue)
    }

    @Test fun newerPlaybackDoesNotRewritePreferredEdition() {
        val saved = Work(root, "自定标题", version = "MP3")
        val edited = Bookshelf.build(catalog, listOf(saved))
        assertEquals("WAV", edited.resume(WorkPosition("1", 1))?.edition)
        assertEquals("MP3", edited.entries.getValue(root).selected)
        assertTrue(edited.sections("青木", GroupWorksBy.TITLE).isEmpty())
        assertEquals(saved, edited.sections("RJ123456", GroupWorksBy.TITLE).single().works.single().work)
        assertTrue(edited.sections("storage", GroupWorksBy.TITLE).isEmpty())
        assertEquals("自定标题", edited.entries.getValue(root).work.name)
    }

    @Test fun namedCreditsComeBeforeUnfilledGroupsWithoutDroppingWorks() {
        val works = listOf(
            Work("/voice/1", "Early", actor = " 、 ", circle = "  "),
            Work("/voice/2", "Noon", actor = "Ben", circle = "Studio"),
            Work("/voice/3", "Evening", actor = "Aya", circle = "Circle")
        )
        val audio = works.mapIndexed { i, work -> track((i + 1).toString(), "WAV", 1, work.key) }
        val book = Bookshelf.build(LibraryCatalog(audio), works)
        val actors = book.sections("", GroupWorksBy.ACTOR)
        val circles = book.sections("", GroupWorksBy.CIRCLE)
        assertEquals(listOf("Aya", "Ben", ""), actors.map { it.title })
        assertEquals(listOf("Circle", "Studio", ""), circles.map { it.title })
        for (groups in listOf(actors, circles)) {
            assertEquals(works.first(), groups.last().works.single().work)
            assertEquals(works.size, groups.sumOf { it.works.size })
        }
        assertEquals(works.first(), book.sections("early", GroupWorksBy.TITLE).single().works.single().work)
    }

    @Test fun aLibraryWithNoCreditsStillHasOneBrowsableGroup() {
        val blank = Work(root, "夜行")
        val book = Bookshelf.build(catalog, listOf(blank))
        for (mode in GroupWorksBy.entries) {
            val only = book.sections("", mode).single()
            assertEquals("", only.title)
            assertEquals(blank, only.works.single().work)
            assertEquals(3, only.works.single().editions.values.sumOf { it.size })
        }
    }

    @Test fun groupsDeduplicatePerformersAndSearchMetadata() {
        val groups = shelf.sections("rj123456", GroupWorksBy.ACTOR)
        assertEquals(setOf("橘", "青木"), groups.map { it.title }.toSet())
        assertTrue(groups.all { it.works.size == 1 })
        assertEquals("Circle", shelf.sections("青木", GroupWorksBy.CIRCLE).single().title)
        assertEquals("夜行", shelf.sections("circle", GroupWorksBy.TITLE).single().works.single().work.name)
        assertTrue(shelf.sections("missing", GroupWorksBy.TITLE).isEmpty())
    }

    @Test fun manualOfflineEntriesRemainRelinkableButCannotResume() {
        val empty = Bookshelf.build(LibraryCatalog(emptyList()), listOf(Work(root, "已移动")))
        assertTrue(empty.entries.getValue(root).tracks.isEmpty())
        assertTrue(empty.trackIds.isEmpty())
        assertNull(empty.resume(WorkPosition("2", 0)))
    }

    @Test fun nestedWorksHaveExclusiveQueues() {
        val nested = track("4", "WAV", 1, "$root/WAV/RJ999999")
        val index = Bookshelf.build(LibraryCatalog(listOf(wav, nested)), emptyList())
        assertEquals(2, index.entries.size)
        assertEquals(listOf(wav), index.locate("1")?.queue)
        assertEquals(listOf(nested), index.locate("4")?.queue)
    }

    @Test fun rejectMissingRowsAndClampTheEndToZero() {
        assertNull(shelf.resume(null))
        assertNull(shelf.resume(WorkPosition("999", 44)))
        assertEquals(0L, shelf.resume(WorkPosition("1", 9000))?.positionMs)
        assertEquals(0L, shelf.resume(WorkPosition("1", -1))?.positionMs)
    }

    @Test fun livePlayerWinsWithoutHittingStorage() = runBlocking {
        val resolve = ResolveResumePoint { error("no query expected") }
        assertNull(resolve(emptyList(), emptyMap(), null))
        assertEquals(WorkPosition("1", 6034), resolve(listOf(1), mapOf(91L to 1L), WorkPosition("91", 6034)))
    }

    @Test fun historyQueriesOnlyRequestedTracksAndTheirOldIds() = runBlocking {
        val resolve = ResolveResumePoint { ids ->
            assertEquals(setOf(1L, 3L, 91L), ids.toSet())
            WorkPosition("91", 1200)
        }
        val result = resolve(listOf(1, 3), mapOf(91L to 1L, 92L to 2L), WorkPosition("2", 5900))
        assertEquals(WorkPosition("1", 1200), result)
    }

    @Test fun staleExternalIdentitiesCannotReplaceTheActiveEdition() = runBlocking {
        val resolve = ResolveResumePoint { WorkPosition("2", 500) }
        assertNull(resolve(listOf(1), emptyMap(), WorkPosition("content://file", 1200)))
    }
}
