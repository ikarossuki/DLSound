package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.di.Components
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.composition.CompositionModel
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers

internal data class IndexedLibrary(
    val compositions: Map<Long, Composition>,
    val catalog: NativeCatalog
)

internal fun CompositionModel.toPlayerAudio() = NativeAudio(
    id = id.toString(), title = title, artist = artist ?: "未知艺术家", duration = duration,
    album = album ?: "未知专辑", comment = comment.orEmpty(), size = size, coverRevision = coverModifyTime
)

internal class PlayerLibrarySource {
    private val component get() = Components.getAppComponent()
    fun catalogs(mediaAllowed: () -> Boolean) = component.libraryRepository().getAllCompositionsObservable(null).switchMapSingle { tracks ->
        Single.fromCallable {
            val locations = component.compositionsDao().getLibraryFileLocations().associateBy { it.id }
            val voice = component.compositionsDao().voiceDocuments().filter { it.uri != null }.associateBy { it.audioId }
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
            IndexedLibrary(tracks.associateBy { it.id }, NativeCatalog(mergeVoiceTracks(audio), audio))
        }.subscribeOn(Schedulers.io())
    }

    fun playlists() = component.compositionsDao().observeLibraryPlaylistRows()
        .observeOn(Schedulers.computation())
        .map { rows ->
            rows.groupBy { it.listId }.map { (id, entries) ->
                PlayerPlaylist(id.toString(), entries.first().name,
                    entries.mapNotNull { it.audioId?.toString() }, entries.mapNotNull { it.entryId?.toString() })
            }
        }
}
