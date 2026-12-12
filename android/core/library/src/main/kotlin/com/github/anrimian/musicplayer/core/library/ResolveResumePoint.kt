package com.github.anrimian.musicplayer.core.library

/** Stored IDs may predate the switch from MediaStore to a document tree. */
fun interface ListeningHistory {
    suspend fun latest(ids: List<Long>): WorkPosition?
}

class ResolveResumePoint(private val history: ListeningHistory) {
    suspend operator fun invoke(
        ids: List<Long>,
        aliases: Map<Long, Long>,
        playing: WorkPosition?,
    ): WorkPosition? {
        if (ids.isEmpty()) return null
        val visible = ids.toHashSet()
        fun canonical(position: WorkPosition?): WorkPosition? {
            val id = position?.id?.toLongOrNull() ?: return null
            val resolved = aliases[id] ?: id
            return if (resolved in visible) WorkPosition(resolved.toString(), position.ms.coerceAtLeast(0)) else null
        }
        canonical(playing)?.let { return it }
        val candidates = ids + aliases.filterValues { it in visible }.keys
        return canonical(history.latest(candidates.distinct()))
    }
}
