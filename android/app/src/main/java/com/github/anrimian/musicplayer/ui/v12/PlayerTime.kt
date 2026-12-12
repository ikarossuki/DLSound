package com.github.anrimian.musicplayer.ui.v12

import java.util.Locale

internal fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
