package com.github.anrimian.musicplayer.ui.v12

import org.json.JSONObject

internal fun PlayerPreferences.backup() = json("layoutMode" to layoutMode.id, "theme" to theme.id, "language" to language.languageCode, "ruby" to ruby,
    "font" to font, "rubyScale" to rubyScale.toDouble(), "depth" to depth, "keepScreenOn" to keepScreenOn, "librarySort" to librarySort.id,
    "speed" to speed.toDouble(), "repeat" to repeat.id, "shuffle" to shuffle)

internal fun JSONObject.restoredKeepScreenOn(current: Boolean): Boolean =
    if (has("keepScreenOn")) getBoolean("keepScreenOn") else current

internal fun json(vararg values: Pair<String, Any?>) = JSONObject().apply {
    values.forEach { (key, value) -> if (value != null) put(key, value) }
}
