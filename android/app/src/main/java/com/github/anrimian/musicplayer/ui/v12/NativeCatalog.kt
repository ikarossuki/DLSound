package com.github.anrimian.musicplayer.ui.v12

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import android.net.Uri
import android.provider.DocumentsContract
import java.util.Locale

internal fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
internal val naturalOrder: Comparator<String> by lazy {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    if (collator is RuleBasedCollator) collator.numericCollation = true
    collator.freeze()
    Comparator { a, b -> collator.compare(a,b) }
}
/** Both Android document URI forms can identify the same physical file as a MediaStore row. */
internal fun canonicalTrackSource(source: String): String {
    if (source.startsWith("/sdcard/")) return "/storage/emulated/0/" + source.removePrefix("/sdcard/")
    if (!source.startsWith("content://") && !source.startsWith("file://")) return source
    val uri = runCatching { java.net.URI(source) }.getOrNull() ?: return source
    if (uri.scheme == "file") return uri.path?.takeIf { it.startsWith('/') }?.let(::canonicalTrackSource) ?: source
    if (uri.authority != "com.android.externalstorage.documents") return source
    val raw = uri.rawPath?.substringAfter("/document/", "")?.takeIf(String::isNotBlank) ?: return source
    val document = runCatching { java.net.URLDecoder.decode(raw.replace("+","%2B"),"UTF-8") }.getOrNull() ?: return source
    val volume = document.substringBefore(':')
    val relative = document.substringAfter(':', "")
    if (volume.isBlank() || '/' in volume || relative.isBlank()) return source
    val root = if (volume.equals("primary", true)) "/storage/emulated/0" else "/storage/$volume"
    return "$root/$relative"
}

/** Room volume paths on upgraded databases may omit the initial slash. */
internal fun libraryFolderPath(folder: String) = canonicalTrackSource("/" + folder.trim('/'))

internal fun trackSource(track: NativeAudio): String {
    val id = track.id
    val folder = track.folder
    val file = track.fileName
    if (folder.isNotEmpty() && folder != "local" && file.isNotEmpty())
        return canonicalTrackSource("/" + (folder.trimEnd('/') + "/" + file).trimStart('/'))
    val direct = canonicalTrackSource(id)
    if (direct != id) return direct
    if (track.parentDocument.isBlank()) return id
    val parent = Uri.parse(track.parentDocument)
    if (parent.authority == "com.android.externalstorage.documents" && file.isNotEmpty()) runCatching {
        val document = DocumentsContract.getDocumentId(parent)
        val volume = document.substringBefore(':')
        return "/" + listOf("storage", if (volume == "primary") "emulated/0" else volume, document.substringAfter(':', ""), file)
            .filter(String::isNotEmpty).joinToString("/")
    }
    return id
}

internal class NativeDirectory(val name: String, val path: String, val parent: String) {
    val children = linkedMapOf<String,NativeDirectory>()
    val tracks = mutableListOf<NativeAudio>()
    var total = 0
}
internal class NativeCatalog(val tracks: List<NativeAudio>, allTracks: List<NativeAudio> = tracks) {
    val byId = allTracks.associateBy { it.id }
    val aliases: Map<Long,Long> = if (allTracks.size==tracks.size) emptyMap() else {
        val visible=tracks.filter { it.voiceWork.isNotEmpty() }.associateBy(::trackSource)
        allTracks.mapNotNull { track->
            val id=visible[trackSource(track)]?.id ?: return@mapNotNull null
            if(id==track.id) null else track.id.toLong() to id.toLong()
        }.toMap()
    }
    val folders = tracks.groupBy { it.folder }
    val artists = tracks.groupBy { it.artist.trim().ifEmpty { "未知艺术家" } }
    val albums = tracks.groupBy { t ->
        val album = t.album
        val dir = t.folder
        val artist = t.albumArtist
        if (t.albumId.isNotEmpty() && album != "未知专辑")
            listOf("id",t.albumId,artist.ifEmpty { dir.replace(Regex("/(?:cd|disc|disk)\\s*\\d+$",RegexOption.IGNORE_CASE),"") })
        else listOf("name",album,artist.ifEmpty { dir },if (artist.isEmpty() && album != "未知专辑") t.artist else "")
    }.mapKeys { albumRouteKey(it.key) }.mapValues { it.value.sortedWith(trackOrder) }
    val root = NativeDirectory("本地音乐","","")
    val directories = mutableMapOf("" to root)
    private val searchTerms = tracks.map { listOf(it.title,it.artist,it.album).joinToString(" ").lowercase() }

    init {
        for (track in tracks) {
            val path = track.folder.trim('/').split('/').filter(String::isNotEmpty)
            val parts = mutableListOf<Pair<String,String>>()
            when {
                path.take(2) == listOf("storage","emulated") && path.size >= 3 -> {
                    parts += path.take(3).joinToString("/") to "内部存储"
                    path.drop(3).forEach { parts += it to it }
                }
                path.firstOrNull() == "storage" && path.size >= 2 -> {
                    parts += path.take(2).joinToString("/") to path[1]
                    path.drop(2).forEach { parts += it to it }
                }
                path.firstOrNull() == "sdcard" -> {
                    parts += "storage/emulated/0" to "内部存储"
                    path.drop(1).forEach { parts += it to it }
                }
                path.isEmpty() || path == listOf("local") -> parts += "unknown" to "本地音乐"
                else -> path.forEach { parts += it to it }
            }
            var current = root
            current.total++
            for ((key,name) in parts) {
                current = current.children.getOrPut(key) {
                    NativeDirectory(name,current.path + "/" + key,current.path).also { directories[it.path] = it }
                }
                current.total++
            }
            current.tracks += track
        }
    }
    fun nearest(path: String): NativeDirectory {
        var key = path
        while (key.isNotEmpty() && key !in directories) key = key.substringBeforeLast('/',"")
        return directories[key] ?: root
    }
    fun search(query: String): List<NativeAudio> {
        val term = query.trim().lowercase()
        return tracks.filterIndexed { i, _ -> term in searchTerms[i] }
    }
    fun sort(items: List<NativeAudio>, order: LibrarySort): List<NativeAudio> {
        if (order == LibrarySort.Default) return items
        val cmp = Comparator<NativeAudio> { a,b ->
            when (order) {
                LibrarySort.DurationAsc, LibrarySort.DurationDesc -> a.duration.compareTo(b.duration)
                LibrarySort.AlbumAsc, LibrarySort.AlbumDesc -> naturalOrder.compare(a.album,b.album).takeIf { it != 0 }
                    ?: compareValuesBy(a,b,{it.discNumber},{it.trackNumber})
                LibrarySort.ArtistAsc, LibrarySort.ArtistDesc -> naturalOrder.compare(a.artist,b.artist)
                else -> naturalOrder.compare(a.title,b.title)
            }
        }.thenComparator { a,b -> naturalOrder.compare(a.title,b.title) }
            .thenComparator { a,b -> naturalOrder.compare(a.id,b.id) }
        return items.sortedWith(if (order in setOf(LibrarySort.DurationDesc, LibrarySort.AlbumDesc, LibrarySort.ArtistDesc, LibrarySort.TitleDesc)) cmp.reversed() else cmp)
    }
    companion object {
        val trackOrder = compareBy<NativeAudio>({it.discNumber},{it.trackNumber})
            .thenComparator { a,b -> naturalOrder.compare(a.fileName.ifEmpty { a.title },b.fileName.ifEmpty { b.title }) }
    }
}
