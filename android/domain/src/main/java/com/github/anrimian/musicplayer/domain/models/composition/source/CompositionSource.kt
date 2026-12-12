package com.github.anrimian.musicplayer.domain.models.composition.source

interface CompositionSource {
    /** The stable identity within the active player type, independent of queue position. */
    val playbackKey: String
}
