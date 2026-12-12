package com.github.anrimian.musicplayer.ui.v12

import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.BrowseLibrary
import com.github.anrimian.musicplayer.core.library.BrowseRequest
import com.github.anrimian.musicplayer.core.library.BrowserPage
import com.github.anrimian.musicplayer.core.library.CollectionLink
import com.github.anrimian.musicplayer.core.library.LibrarySort
import com.github.anrimian.musicplayer.core.library.LibraryView
import com.github.anrimian.musicplayer.core.library.PlayerPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

internal class NativeLibrary(private val ui:NativePlayerScreen,saved:Bundle?) {
    var section by mutableStateOf(ui.host.layoutMode.visible(Section.entries.find { it.name.equals(saved?.getString("native.section"),true) }))
        private set
    private var group by mutableStateOf(saved?.getString("native.group").orEmpty())
    var searching by mutableStateOf(saved?.getBoolean("native.searching")==true)
        private set
    private var query by mutableStateOf(saved?.getString("native.query").orEmpty())
    private val browser get()=ui.state.library.browser
    private val tree get()=browser.tree
    private val path get()=browser.path
    private val lists get()=ui.state.library.playlists
    fun save(out:Bundle){out.putString("native.section",section.name);out.putString("native.group",group)
        out.putBoolean("native.searching",searching);out.putString("native.query",query)}
    fun select(value:Section){section=value;group="";searching=false;query=""}
    fun back():Boolean {
        when {
            searching -> {searching=false;query=""}
            section==Section.Folders && tree && ui.catalog.nearest(path).path.isNotEmpty() -> navigate(ui.catalog.nearest(path).parent)
            group.isNotEmpty() -> group=""
            else -> return false
        }
        return true
    }
    private fun navigate(next:String)=ui.host.saveBrowser(tree,next)
    private fun enterGroup(key:String){group=key}
    private val view get() = when (section) {
        Section.Albums -> LibraryView.ALBUMS
        Section.Artists -> LibraryView.ARTISTS
        Section.Playlists -> LibraryView.PLAYLISTS
        else -> if (tree) LibraryView.TREE else LibraryView.FOLDERS
    }

    @Composable fun Show() = with(ui) {
        if (section == Section.Works) { works.Show(Destination(Page.Library)); return@with }
        if (section == Section.Me) { settings.Profile(); return@with }
        val dir = catalog.nearest(path)
        val location = if (view == LibraryView.TREE) dir.path else group
        val nested = location.isNotEmpty()
        val selectedList = lists.find { section == Section.Playlists && it.id == group }
        val title = when {
            !nested -> section.title
            view == LibraryView.TREE -> dir.name
            section == Section.Folders -> catalog.folders[group]?.firstOrNull()?.folderName ?: group
            section == Section.Albums -> catalog.albums[group]?.firstOrNull()?.album ?: "专辑"
            group == BrowseLibrary.FAVORITES -> "我的收藏"
            else -> selectedList?.name ?: group
        }
        val firstPlaylist = section == Section.Playlists && !nested && lists.isEmpty()
        if (searching) {
            val hint = when {
                section == Section.Playlists && !nested -> "搜索歌单名"
                view == LibraryView.TREE && nested -> "搜索本目录与子目录"
                nested -> "搜索当前列表"
                else -> "曲名、音乐人、专辑或文件名"
            }
            SearchHeader(query, hint, hint, { query = it }) { back() }
        } else {
            val up = if (view == LibraryView.TREE) "返回上一级目录" else "返回列表"
            Header(title, if (nested) up else null) {
                if (!firstPlaylist) Tool(R.drawable.dls_search, "搜索") { searching = true }
                when {
                    section == Section.Folders -> Tool(R.drawable.dls_more, "更多") {
                        menu("文件夹", buildList {
                            add(SheetAction("刷新音乐库", R.drawable.dls_refresh, host::refresh))
                            add(SheetAction("手选音频文件夹", R.drawable.dls_folder, host::pickAudioFolder))
                            if (!state.environment.mediaPermission) add(SheetAction("允许访问音乐库", R.drawable.dls_settings, host::requestMedia))
                            if (prefs.layoutMode == LayoutMode.Classic) add(SheetAction("作品库", R.drawable.dls_library) { go(Page.Works) })
                        })
                    }
                    section == Section.Playlists && !nested && !firstPlaylist ->
                        Tool(R.drawable.dls_add, "新建歌单") { namePlaylist() }
                    selectedList != null -> Tool(R.drawable.dls_edit, "编辑歌单") { editPlaylist(selectedList) }
                }
            }
            if (section == Section.Folders) DirectoryControls()
        }
        if (!state.environment.mediaPermission && catalog.tracks.isEmpty() &&
            section != Section.Playlists && !state.library.loading) {
            Block("可读取设备音乐库，或只选择一个音频文件夹。")
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Control("允许访问音乐库", Modifier.fillMaxWidth(), true, run = host::requestMedia)
                Control("手选音频文件夹", Modifier.fillMaxWidth(), run = host::pickAudioFolder)
            }
            return@with
        }
        val request = BrowseRequest(view, location, query.takeIf { searching }, prefs.librarySort)
        val browser = remember(catalog, lists, state.library.favorites) {
            BrowseLibrary(catalog, lists, state.library.favorites)
        }
        val result = remember(request, browser) { mutableStateOf<BrowserPage?>(null) }
        LaunchedEffect(request, browser) { result.value = withContext(Dispatchers.Default) { browser(request) } }
        val page = result.value ?: return@with
        if (page.tracks.isEmpty() && page.collections.isEmpty()) {
            Block(when {
                searching -> "没有匹配的结果"
                state.library.loading -> "正在读取音乐库…"
                group == BrowseLibrary.FAVORITES -> "播放时点封面下的爱心，即可收藏音轨。"
                selectedList != null -> "在音轨的更多操作中选择「加入歌单」。"
                else -> state.library.error.ifEmpty { "这里还没有音轨" }
            })
            return@with
        }
        scrollHolder.SaveableStateProvider("browse/$section/$tree/$location/$searching") {
            val scrolling = rememberLazyListState()
            val tracks = page.tracks
            val list = selectedList
            LazyColumn(Modifier.fillMaxWidth(), state = scrolling,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
                items(page.collections, key = { "collection/" + it.key }) { collection -> CollectionRow(collection) }
                if (firstPlaylist && !searching && !state.library.loading) {
                    item(key = "new-playlist") {
                        Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                            Control("新建歌单", Modifier.fillMaxWidth(), icon = R.drawable.dls_add) { namePlaylist() }
                            Label("可以从任意音轨的更多菜单加入歌单。", 13, color = muted,
                                modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                }
                if (tracks.isNotEmpty()) {
                    item(key = "play-all") {
                        val label = if (!searching && view == LibraryView.TREE) "播放本层" else "播放全部"
                        ListRow(NativeRow("$label · ${tracks.size} 首", icon = R.drawable.dls_play,
                            extraIcon = R.drawable.dls_sort, extraLabel = "曲目排序",
                            extra = if (list == null && tracks.size > 1) ({ sort() }) else null) { play(tracks) })
                    }
                    itemsIndexed(tracks, key = { i, track -> "entry/" + (page.entryIds.getOrNull(i)?.takeIf(String::isNotBlank)
                        ?: "$i/${track.id}") }) { index, track ->
                        val active = current?.id == track.id
                        val detail = subtitle(track) + " · " + clock(track.duration)
                        ListRow(NativeRow(track.title, detail, if (active) R.drawable.dls_volume else 0,
                            number = index + 1, extraIcon = R.drawable.dls_horizontal_more,
                            extraLabel = "更多操作：" + track.title, active = active, trackId = track.id,
                            extra = { trackMenu(track, tracks, index, list, page.entryIds.getOrNull(index)?.takeIf(String::isNotBlank)) }
                        ) { play(tracks, index) })
                    }
                }
            }
        }
    }

    @Composable private fun DirectoryControls() = with(ui) {
        Segments(listOf("平铺列表", "按目录浏览"), if (tree) 1 else 0,
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) { choice ->
            val useTree = choice == 1
            if (tree != useTree) {
                val first = catalog.folders[group]?.firstOrNull()
                val next = if (useTree && first != null) catalog.directories.values
                    .find { first in it.tracks }?.path.orEmpty() else path
                host.saveBrowser(useTree, next)
                group = ""
            }
        }
        if (!tree) return@with
        val dir = catalog.nearest(path)
        val scroll = rememberScrollState()
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            generateSequence(dir) { if (it.path.isEmpty()) null else catalog.directories[it.parent] }
                .toList().asReversed().forEachIndexed { i, node ->
                    if (i > 0) Glyph(R.drawable.dls_right, 12, muted)
                    Box(Modifier.heightIn(min = 48.dp).clickable(enabled = node != dir) { navigate(node.path) }
                        .padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                        Label(node.name, 13, color = if (node == dir) ink else green, bold = node == dir)
                    }
                }
        }
        LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    }

    @Composable private fun CollectionRow(item: CollectionLink) = with(ui) {
        val playlist = section == Section.Playlists
        val album = section == Section.Albums
        val first = item.firstTrack
        val icon = when {
            playlist && item.key == BrowseLibrary.FAVORITES -> R.drawable.dls_heart
            playlist || album -> R.drawable.dls_record_cover
            section == Section.Artists -> R.drawable.dls_headphones
            else -> R.drawable.dls_folder
        }
        val count = "${item.count} 首"
        val small = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360 ||
            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
        val detail = when {
            small && icon == R.drawable.dls_folder -> count
            album && first != null -> first.albumArtist.ifEmpty { first.folderName.ifEmpty { first.artist } } + " · " + count
            playlist -> count
            else -> ""
        }
        ListRow(NativeRow(item.title, detail, icon, meta = if (detail.isBlank()) count else "",
            chevron = true, artwork = if (playlist || album) first else null, titleLines = 2) {
            searching = false
            query = ""
            if (view == LibraryView.TREE) navigate(item.key) else enterGroup(item.key)
        })
    }

    private fun sort() = with(ui) {
        choose("曲目排序",LibrarySort.entries.map {it.label},prefs.librarySort.ordinal){host.sortOrder(LibrarySort.entries[it])}
    }
    private fun namePlaylist(playlist: PlayerPlaylist? = null, initial: AudioTrack? = null) = with(ui) {
        prompts.input(if (playlist == null) "新建歌单" else "重命名歌单", "歌单名",
            playlist?.name.orEmpty(), validate = { name ->
                when {
                    name.length > 60 -> "歌单名最多 60 个字符"
                    lists.any { it.name == name && it.id != playlist?.id } -> "已有同名歌单"
                    else -> null
                }
            }) { name ->
            when {
                playlist != null -> host.renamePlaylist(playlist.id.toLong(), name)
                initial == null -> host.createPlaylist(name)
                else -> host.createPlaylist(name, initial.id.toLong()) { host.error("已加入「$name」") }
            }
        }
    }

    private fun editPlaylist(playlist: PlayerPlaylist) = with(ui) {
        menu("编辑歌单", listOf(
            SheetAction("重命名歌单", R.drawable.dls_edit) { namePlaylist(playlist) },
            SheetAction("删除歌单", R.drawable.ic_delete_outline) {
                confirm("删除歌单", "删除「${playlist.name}」及其中的歌单记录？音频文件会保留。", "删除", destructive = true) {
                    host.deletePlaylist(playlist.id.toLong()) { group = "" }
                }
            }
        ))
    }

    fun addToPlaylist(t: AudioTrack) = with(ui) {
        fun create() = namePlaylist(initial = t)
        if (lists.isEmpty()) create() else menu("加入歌单", buildList {
            add(SheetAction("新建歌单", R.drawable.dls_add) { create() })
            lists.forEach { list ->
                add(SheetAction(list.name, R.drawable.dls_queue) {
                    val sameFile = list.trackIds.any { catalog.visibleId(it) == catalog.visibleId(t.id) }
                    if (sameFile) {
                        confirm("再次加入歌单", "「${list.name}」已有这首音轨。确定再添加一次吗？", "再次加入") {
                            host.addToPlaylist(list.id.toLong(), t.id.toLong(), repeat = true)
                        }
                    } else host.addToPlaylist(list.id.toLong(), t.id.toLong())
                })
            }
        })
    }
    fun isFavorite(track: AudioTrack): Boolean = with(ui) {
        catalog.visibleId(track.id) in catalog.visibleFavorites(state.library.favorites)
    }

    fun favoriteTitle(t: AudioTrack) = if (isFavorite(t)) "取消收藏" else "收藏音轨"
    fun favoriteAction(t: AudioTrack): SheetAction {
        val icon = if (isFavorite(t)) R.drawable.dls_heart_filled else R.drawable.dls_heart
        return SheetAction(favoriteTitle(t), icon) { ui.host.favorite(t.id) }
    }

    fun trackMenu(
        t: AudioTrack, order: List<AudioTrack>, i: Int, userList: PlayerPlaylist?, entry: String?
    ) = with(ui) {
        menu(t.title, buildList {
            add(SheetAction("立即播放", R.drawable.dls_play) { play(order, i) })
            add(SheetAction("下一首播放", R.drawable.dls_next) { host.appendTrack(t.id.toLong(), true) })
            add(SheetAction("加入播放队列", R.drawable.dls_queue) { host.appendTrack(t.id.toLong(), false) })
            add(favoriteAction(t))
            add(SheetAction("加入歌单", R.drawable.ic_playlist_plus) { addToPlaylist(t) })
            if (userList != null && entry != null) {
                add(SheetAction("从当前歌单移除", R.drawable.ic_playlist_remove) {
                    host.removeFromPlaylist(userList.id.toLong(), entry)
                })
            }
        })
    }

    @Composable fun External()=with(ui) {
        Header(learning.folderLabel.ifBlank { "音频文件夹" },if(learning.canGoUp) "返回上一级目录" else "返回曲库")
        if(learning.browsing) Block("正在读取文件夹…")
        Rows(learning.files.map { file ->
            NativeRow(file.name,icon=if(file.directory) R.drawable.dls_folder else R.drawable.dls_headphones,chevron=file.directory) {
                host.folderOpen(file){if(!file.directory) openPlayer(PlayerTab.Lyrics)}
            }
        },"external/"+learning.folder)
    }
    @Composable fun Queue()=with(ui) {
        val entries=transport.entries
        var drag by remember { mutableStateOf<QueueReorder?>(null) }
        val rows=drag?.order ?: entries
        Header("播放队列","关闭播放队列",description="播放队列，${rows.size} 首音轨")
        if (rows.isEmpty()) {
            Label("播放队列已清空", 15, color = muted, modifier = Modifier.padding(vertical = 20.dp))
            return@with
        }
        if (rows.size > 1) Label("共 ${rows.size} 首 · 长按曲目可拖动排序", 13, color = muted, modifier = Modifier.padding(vertical = 6.dp))
        val listState=rememberLazyListState(transport.index.coerceAtLeast(0))
        val reorder=rememberReorderableLazyListState(listState){from,to->
            val draft = drag ?: QueueReorder(host.uiModel.transport.value.entries, from.key as String)
            drag = draft.over(to.key as String)
        }
        val height=minOf(70*rows.size.coerceIn(1,10),(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp*.53f).toInt())
        LazyColumn(Modifier.fillMaxWidth().height(height.dp),state=listState) {
            itemsIndexed(rows,key={_,item->item.itemId}) { i,entry->
                ReorderableItem(reorder,key=entry.itemId) {
                    Box(Modifier.longPressDraggableHandle(onDragStopped={
                        drag?.let { draft ->
                            draft.targetOnDrop(host.uiModel.transport.value.entries)?.let { target ->
                                host.moveQueueItem(draft.dragged.toLong(),target.toLong())
                            }
                        }
                        drag=null
                    })) {
                        val t=entry.audio
                        val selected=entry.itemId==transport.itemId
                        ListRow(NativeRow(t.title,subtitle(t),if(selected) R.drawable.dls_volume else 0,
                            extraIcon=R.drawable.dls_close,extraLabel="从队列移除 "+t.title,active=selected,number=i+1,identity=entry.itemId,
                            extra={host.removeQueueItem(entry.itemId.toLong())}){host.jumpTo(entry.itemId.toLong())})
                    }
                }
            }
        }
        TextButton(modifier = Modifier.fillMaxWidth(), onClick={if(entries.isNotEmpty()) confirm("清空播放队列","清空当前队列中的 ${entries.size} 首音轨？", "清空", destructive = true, run = host::clearQueue)}) { Label("清空播放队列",15, color = danger) }
    }
}
