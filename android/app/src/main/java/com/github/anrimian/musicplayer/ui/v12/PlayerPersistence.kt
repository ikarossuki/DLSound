package com.github.anrimian.musicplayer.ui.v12

import org.json.JSONArray
import org.json.JSONObject

internal fun NativeAudio.backupMetadata() = json("id" to id, "title" to title, "artist" to artist,
    "album" to album, "folder" to folder, "folderName" to folderName, "fileName" to fileName,
    "size" to size, "duration" to duration, "voiceWork" to voiceWork)

internal fun PlayerPreferences.backup() = json("layoutMode" to layoutMode.id, "theme" to theme.id, "language" to language.languageCode, "ruby" to ruby,
    "font" to font, "rubyScale" to rubyScale.toDouble(), "depth" to depth, "keepScreenOn" to keepScreenOn, "librarySort" to librarySort.id,
    "speed" to speed.toDouble(), "repeat" to repeat.id, "shuffle" to shuffle)

internal fun JSONObject.restoredKeepScreenOn(current: Boolean): Boolean =
    if (has("keepScreenOn")) getBoolean("keepScreenOn") else current

internal fun StudyRecords.library() = StudyLibrary(
    list("works").objects().map { Work(it.text("key"), it.text("name"), it.text("actor"), it.text("circle"), it.text("version"), it.text("origin").ifEmpty { null }) },
    list("bookmarks").objects().map { Bookmark(it.text("key"), it.text("source"), it.text("title"),
        it.text("name"), it.getLong("start"), if (it.has("end")) it.getLong("end") else null, it.getLong("created")) }.sortedByDescending { it.created }
)
internal fun StudyRecords.save(work: Work) = update("works", work.key, json("key" to work.key, "name" to work.name,
    "actor" to work.actor, "circle" to work.circle, "version" to work.version, "origin" to work.origin).toString(), false)
internal fun StudyRecords.save(mark: Bookmark) = update("bookmarks", mark.key, json("key" to mark.key, "source" to mark.source,
    "name" to mark.name, "title" to mark.title, "start" to mark.start, "end" to mark.end, "created" to mark.created).toString(), false)

internal data class RestoreSession(val key: String, val doc: JSONObject, val matches: BackupMatches)

internal fun json(vararg values: Pair<String, Any?>) = JSONObject().apply {
    values.forEach { (key, value) -> if (value != null) put(key, value) }
}
internal fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
internal fun JSONObject.text(key: String, fallback: String = "") = if (isNull(key)) fallback else optString(key, fallback)
// Keep saved album-detail routes readable after an in-place upgrade.
internal fun albumRouteKey(parts: List<String>) = JSONArray(parts).toString()
