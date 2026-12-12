package com.github.anrimian.musicplayer.ui.v12

/** Queue IDs identify individual entries, including repeated copies of the same audio file. */
internal data class QueueReorder(
    val original: List<NativeQueueEntry>,
    val dragged: String,
    val order: List<NativeQueueEntry> = original
) {
    fun over(target: String): QueueReorder {
        val from = order.indexOfFirst { it.itemId == dragged }
        val to = order.indexOfFirst { it.itemId == target }
        if (from < 0 || to < 0 || from == to) return this
        val next = order.toMutableList()
        next.add(to, next.removeAt(from))
        return copy(order = next)
    }

    fun targetOnDrop(latest: List<NativeQueueEntry>): String? {
        if (latest.size != original.size || original.indices.any { original[it].itemId != latest[it].itemId }) return null
        val destination = order.indexOfFirst { it.itemId == dragged }
        return original.getOrNull(destination)?.itemId?.takeUnless { it == dragged }
    }
}
