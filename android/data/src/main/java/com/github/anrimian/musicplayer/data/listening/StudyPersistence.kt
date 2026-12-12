package com.github.anrimian.musicplayer.data.listening

import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.Bookmark
import com.github.anrimian.musicplayer.core.library.StudyLibrary
import com.github.anrimian.musicplayer.core.library.Work
import org.json.JSONArray
import org.json.JSONObject

fun AudioTrack.backupMetadata() = json("id" to id, "title" to title, "artist" to artist,
    "album" to album, "folder" to folder, "folderName" to folderName, "fileName" to fileName,
    "size" to size, "duration" to duration, "voiceWork" to voiceWork)

fun StudyRecords.library() = StudyLibrary(
    list("works").objects().map { Work(it.text("key"), it.text("name"), it.text("actor"), it.text("circle"), it.text("version"), it.text("origin").ifEmpty { null }) },
    list("bookmarks").objects().map { Bookmark(it.text("key"), it.text("source"), it.text("title"),
        it.text("name"), it.getLong("start"), if (it.has("end")) it.getLong("end") else null, it.getLong("created")) }.sortedByDescending { it.created }
)
fun StudyRecords.save(work: Work) = update("works", work.key, json("key" to work.key, "name" to work.name,
    "actor" to work.actor, "circle" to work.circle, "version" to work.version, "origin" to work.origin).toString(), false)
fun StudyRecords.save(mark: Bookmark) = update("bookmarks", mark.key, json("key" to mark.key, "source" to mark.source,
    "name" to mark.name, "title" to mark.title, "start" to mark.start, "end" to mark.end, "created" to mark.created).toString(), false)

internal fun json(vararg values: Pair<String, Any?>) = JSONObject().apply {
    values.forEach { (key, value) -> if (value != null) put(key, value) }
}
internal fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
internal fun JSONObject.text(key: String, fallback: String = "") = if (isNull(key)) fallback else optString(key, fallback)
