package com.github.anrimian.musicplayer.core.library

/** One work may have multiple editions containing identically named tracks. */
data class ShelfWork(val work: Work, val editions: Map<String, List<AudioTrack>>) {
    val selected = work.version.takeIf(editions::containsKey) ?: editions.keys.firstOrNull()
    val tracks get() = editions[selected].orEmpty()
    val cover get() = tracks.firstOrNull()
    val credits get() = listOf(work.actor, work.circle).filter(String::isNotBlank).joinToString(" · ")
    val number = VoiceWorks.rj.find(work.key.substringAfterLast('/'))?.value.orEmpty()
}

enum class GroupWorksBy { TITLE, ACTOR, CIRCLE }

data class ShelfGroup(val title: String, val works: List<ShelfWork>)
data class ListeningPlan(val entry: ShelfWork, val edition: String, val index: Int, val positionMs: Long) {
    val queue get() = entry.editions.getValue(edition)
    val track get() = queue[index]
}

/** Built once per catalog or metadata change. Filtering never descends into directories. */
class Bookshelf private constructor(
    val entries: Map<String, ShelfWork>,
    private val order: Comparator<String>,
) {
    private val trackIndex = buildMap<String, ListeningPlan> {
        this@Bookshelf.entries.values.forEach { entry ->
            entry.editions.forEach { (edition, tracks) ->
                tracks.forEachIndexed { i, track -> put(track.id, ListeningPlan(entry, edition, i, 0L)) }
            }
        }
    }
    val trackIds = trackIndex.keys.mapNotNull(String::toLongOrNull)

    fun locate(id: String): ListeningPlan? = trackIndex[id]
    fun resume(position: WorkPosition?): ListeningPlan? {
        val plan = position?.let { locate(it.id) } ?: return null
        return plan.copy(positionMs = position.ms.takeIf { it in 0 until plan.track.duration } ?: 0L)
    }

    fun sections(query: String, groupBy: GroupWorksBy): List<ShelfGroup> {
        val term = query.trim()
        val result = linkedMapOf<String, MutableList<ShelfWork>>()
        for (entry in entries.values) {
            val work = entry.work
            if (term.isNotEmpty() && listOf(work.name, entry.number, work.actor, work.circle).none { it.contains(term, true) }) continue
            val groups = when (groupBy) {
                GroupWorksBy.TITLE -> listOf("")
                GroupWorksBy.CIRCLE -> listOf(work.circle.trim())
                GroupWorksBy.ACTOR -> work.actor.split(actorSeparator).map(String::trim)
                    .filter(String::isNotEmpty).distinct().ifEmpty { listOf("") }
            }
            for (key in groups) result.getOrPut(key) { mutableListOf() }.add(entry)
        }
        // Compare after grouping so locale-equivalent names never collapse into one credit.
        // Keep uncatalogued works accessible after the people and circles the user is looking for.
        return result.map { (title, works) -> ShelfGroup(title, works) }
            .sortedWith(compareBy<ShelfGroup> { it.title.isEmpty() }.thenBy(order, ShelfGroup::title))
    }

    companion object {
        private val actorSeparator = Regex("[,，、；;]")
        val Empty = Bookshelf(emptyMap(), String.CASE_INSENSITIVE_ORDER)

        fun build(catalog: LibraryCatalog, overrides: List<Work>): Bookshelf {
            val roots = catalog.directories.values.asSequence().filter { VoiceWorks.rj.containsMatchIn(it.name) }
                .mapTo(linkedSetOf()) { it.path }
            catalog.tracks.mapNotNullTo(roots) { it.voiceWork.takeIf(String::isNotBlank) }
            val saved = overrides.associateBy(Work::key)
            roots.addAll(saved.keys)
            val works = roots.map { VoiceWorks.work(it, saved[it]) }
                .sortedWith(compareBy<Work, String>(catalog.naturalOrder, Work::name).thenBy(Work::key))
            return Bookshelf(works.associate { work ->
                work.key to ShelfWork(work, workVersions(catalog.directories[work.key], roots, catalog.trackOrder))
            }, catalog.naturalOrder)
        }
    }
}
