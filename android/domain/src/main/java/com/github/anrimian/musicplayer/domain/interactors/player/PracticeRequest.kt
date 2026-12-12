package com.github.anrimian.musicplayer.domain.interactors.player

/** Validated before a bookmark is allowed to change the queue. */
sealed interface PracticeRequest {
    data object Stop : PracticeRequest

    class Clip(
        val start: Long, val end: Long?, duration: Long,
        val passes: Int = 1, val pauseAtEnd: Boolean = false
    ) : PracticeRequest {
        init {
            require(start in 0 until duration && (end == null || end in (start + 1)..duration)) {
                "请检查复听的起止时间"
            }
            require(passes in 0..99) { "请检查播放遍数" }
        }
    }

    class Sentences(bounds: List<LongRange>, duration: Long, val passes: Int) : PracticeRequest {
        val bounds = bounds.toList()

        init {
            require(passes in 1..99) { "请为每句选择有限的播放遍数" }
            require(this.bounds.isNotEmpty()) { "当前位置之后没有可练习的台词" }
            require(this.bounds.all { it.first >= 0 && it.first < it.last && it.last <= duration }) {
                "台词时间已变化，请重新打开复听面板"
            }
        }
    }
}
