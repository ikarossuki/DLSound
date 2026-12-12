package com.github.anrimian.musicplayer.data.listening

import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.LibraryCatalog
import com.github.anrimian.musicplayer.core.library.PlayerPlaylist
import com.github.anrimian.musicplayer.core.library.mergeVoiceTracks
import com.github.anrimian.musicplayer.data.database.dao.compositions.CompositionsDao
import com.github.anrimian.musicplayer.data.database.dao.compositions.LibraryPlaylistRow
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.composition.CompositionModel
import com.github.anrimian.musicplayer.domain.repositories.LibraryRepository
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.json.JSONArray

data class IndexedLibrary(
    val compositions: Map<Long, Composition>,
    val catalog: LibraryCatalog
)

fun CompositionModel.toPlayerAudio() = AudioTrack(
    id = id.toString(), title = title, artist = artist ?: "未知艺术家", duration = duration,
    album = album ?: "未知专辑", comment = comment.orEmpty(), size = size, coverRevision = coverModifyTime
)

class CatalogRepository(
    private val library: LibraryRepository,
    private val dao: CompositionsDao,
) {
    fun catalogs(mediaAllowed: () -> Boolean) = library.getAllCompositionsObservable(null).switchMapSingle { tracks ->
        Single.fromCallable {
            val locations = dao.getLibraryFileLocations().associateBy { it.id }
            val voice = dao.voiceDocuments().filter { it.uri != null }.associateBy { it.audioId }
            val hasMedia = mediaAllowed()
            val audio = tracks.filter { it.id in voice || hasMedia }.map { track ->
                val doc = voice[track.id]
                val folder = doc?.path?.substringBeforeLast('/')
                val location = locations[track.id]
                track.toPlayerAudio().copy(
                    folder = folder ?: location?.folder ?: "local",
                    albumId = location?.albumId?.toString().orEmpty(),
                    albumArtist = location?.albumArtist.orEmpty(),
                    discNumber = location?.discNumber?.toInt() ?: 1,
                    trackNumber = location?.trackNumber?.toInt() ?: Int.MAX_VALUE,
                    voiceWork = doc?.workPath.orEmpty(), folderCover = doc?.folderCover.orEmpty(), workCover = doc?.workCover.orEmpty(),
                    parentDocument = doc?.parentUri.orEmpty(),
                    folderName = folder?.substringAfterLast('/') ?: location?.folder?.substringAfterLast('/') ?: "本地音乐",
                    fileName = doc?.path?.substringAfterLast('/') ?: location?.fileName ?: track.title
                )
            }
            IndexedLibrary(tracks.associateBy { it.id }, LibraryCatalog(mergeVoiceTracks(audio), audio, naturalOrder, ::albumRouteKey))
        }.subscribeOn(Schedulers.io())
    }

    fun playlists() = dao.observeLibraryPlaylistRows()
        .observeOn(Schedulers.computation())
        .map { rows -> rows.toPlayerPlaylists() }
}

internal fun List<LibraryPlaylistRow>.toPlayerPlaylists() = groupBy { it.listId }.map { (id, entries) ->
    // A LEFT JOIN includes an empty row for a new playlist. Never let track and entry IDs drift.
    val members = entries.mapNotNull { row ->
        val track = row.audioId ?: return@mapNotNull null
        val entry = row.entryId ?: return@mapNotNull null
        track.toString() to entry.toString()
    }
    val (tracks, slots) = members.unzip()
    PlayerPlaylist(id.toString(), entries.first().name, tracks, slots)
}

// Keep saved album-detail routes readable after an in-place upgrade.
internal fun albumRouteKey(parts: List<String>) = JSONArray(parts).toString()
