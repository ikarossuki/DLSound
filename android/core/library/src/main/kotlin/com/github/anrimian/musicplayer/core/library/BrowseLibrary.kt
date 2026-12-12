package com.github.anrimian.musicplayer.core.library

enum class LibraryView { FOLDERS, TREE, ALBUMS, ARTISTS, PLAYLISTS }

data class BrowseRequest(
    val view: LibraryView,
    val location: String = "",
    val search: String? = null,
    val order: LibrarySort = LibrarySort.Default
)

data class CollectionLink(
    val key: String,
    val title: String,
    val count: Int,
    val firstTrack: AudioTrack? = null
)

/** A playlist can contain several copies of one file. Entry IDs identify the copy to remove. */
data class BrowserPage(
    val collections: List<CollectionLink> = emptyList(),
    val tracks: List<AudioTrack> = emptyList(),
    val entryIds: List<String> = emptyList()
)

class BrowseLibrary(
    private val catalog: LibraryCatalog,
    private val playlists: List<PlayerPlaylist>,
    favorites: Set<String>
) {
    private val saved = catalog.visibleFavorites(favorites)

    operator fun invoke(request: BrowseRequest): BrowserPage {
        val key = request.location
        val term = request.search?.trim()
        if (request.view == LibraryView.PLAYLISTS) return playlists(key, term, request.order)
        if (key.isEmpty() && term != null) {
            return BrowserPage(tracks = catalog.sort(catalog.search(term), request.order))
        }
        if (request.view == LibraryView.TREE) {
            val dir = catalog.nearest(key)
            if (term != null) {
                val prefix = dir.path + "/"
                val matches = catalog.search(term).filter {
                    val path = libraryFolderPath(it.folder)
                    path == dir.path || path.startsWith(prefix)
                }
                return BrowserPage(tracks = catalog.sort(matches, request.order))
            }
            val next = dir.children.values.sortedWith(compareBy(catalog.naturalOrder) { it.name })
                .map { CollectionLink(it.path, it.name, it.total) }
            return BrowserPage(next, catalog.sort(dir.tracks, request.order))
        }
        val groups = when (request.view) {
            LibraryView.ARTISTS -> catalog.artists
            LibraryView.ALBUMS -> catalog.albums
            else -> catalog.folders
        }
        if (key.isNotEmpty()) {
            val tracks = groups[key].orEmpty().filter { term == null || it.matchesTerm(term) }
            return BrowserPage(tracks = catalog.sort(tracks, request.order))
        }
        val items = groups.map { (id, tracks) ->
            val first = tracks.first()
            val title = when (request.view) {
                LibraryView.ARTISTS -> id
                LibraryView.ALBUMS -> first.album
                else -> first.folderName
            }
            CollectionLink(id, title, tracks.size, first)
        }.sortedWith(compareBy(catalog.naturalOrder) { it.title })
        return BrowserPage(items)
    }

    private fun playlists(key: String, term: String?, order: LibrarySort): BrowserPage {
        if (key.isEmpty()) {
            val items = buildList {
                add(CollectionLink(FAVORITES, "我的收藏", saved.size))
                for (playlist in playlists) {
                    val first = playlist.trackIds.firstNotNullOfOrNull(catalog.byId::get)
                    add(CollectionLink(playlist.id, playlist.name, playlist.trackIds.size, first))
                }
            }
            return BrowserPage(items.filter { term == null || it.title.contains(term, true) })
        }
        if (key == FAVORITES) {
            return BrowserPage(tracks = catalog.sort(catalog.tracks.filter {
                it.id in saved && (term == null || it.matchesTerm(term))
            }, order))
        }
        val list = playlists.find { it.id == key } ?: return BrowserPage()
        val matches = list.trackIds.mapIndexedNotNull { index, id ->
            val track = catalog.byId[id] ?: return@mapIndexedNotNull null
            if (term != null && !track.matchesTerm(term)) return@mapIndexedNotNull null
            track to list.entryIds.getOrNull(index).orEmpty()
        }
        return BrowserPage(tracks = matches.map { it.first }, entryIds = matches.map { it.second })
    }

    private fun AudioTrack.matchesTerm(term: String) = searchableText().contains(term, ignoreCase = true)

    companion object {
        const val FAVORITES = "favorites"
    }
}

internal fun AudioTrack.searchableText() = listOf(title, artist, album, fileName).joinToString(" ")
