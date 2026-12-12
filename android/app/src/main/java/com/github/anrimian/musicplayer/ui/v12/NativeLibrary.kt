package com.github.anrimian.musicplayer.ui.v12

import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

internal class NativeLibrary(private val ui:NativePlayerScreen,saved:Bundle?) {
    var section by mutableStateOf(ui.host.layoutMode.visible(Section.entries.find { it.name.equals(saved?.getString("native.section"),true) }))
        private set
    private var group by mutableStateOf(saved?.getString("native.group").orEmpty())
    private var searching by mutableStateOf(saved?.getBoolean("native.searching")==true)
    private var query by mutableStateOf(saved?.getString("native.query").orEmpty())
    private val browser get()=ui.state.library.browser
    private val tree get()=browser.tree
    private val path get()=browser.path
    private val lists get()=ui.state.library.playlists
    private val selectedList get()=lists.find { section==Section.Playlists && it.id==group }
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
    @Composable fun Show()=with(ui) {
        if(section==Section.Works){works.Show(Destination(Page.Library));return@with}
        if(section==Section.Me){settings.Profile();return@with}
        val dir=catalog.nearest(path)
        val nested=group.isNotEmpty() || section==Section.Folders && tree && dir.path.isNotEmpty()
        val title=when {
            section==Section.Folders && tree && dir.path.isNotEmpty()->dir.name
            group.isEmpty()->section.title
            section==Section.Folders->catalog.folders[group]?.firstOrNull()?.folderName ?: group
            section==Section.Albums->catalog.albums[group]?.firstOrNull()?.album ?: "专辑"
            group=="favorites"->"我的收藏"
            else->selectedList?.name ?: group
        }
        if(searching) Row(verticalAlignment=Alignment.CenterVertically) {
            Tool(R.drawable.dls_back,"关闭搜索"){back()}
            Field(query,{query=it},"搜索曲名、音乐人或专辑",modifier=Modifier.weight(1f),focus=true)
            Tool(R.drawable.dls_close,"清空搜索"){query=""}
        } else Header(title,if(nested) if(tree && section==Section.Folders) "返回上一级目录" else "返回列表" else null) {
            if(section==Section.Folders) Tool(R.drawable.dls_refresh,"刷新音乐库",run=host::refresh)
            Tool(R.drawable.dls_search,"搜索"){searching=true}
            if(section==Section.Folders) Tool(R.drawable.dls_more,"更多"){menu("更多",buildList { if(prefs.layoutMode==LayoutMode.Classic) add("作品库" to {go(Page.Works)}); add("手选音频文件夹" to host::pickAudioFolder) })}
            if(section==Section.Playlists && group.isEmpty()) Tool(R.drawable.dls_add,"新建歌单"){editPlaylist(null)}
        }
        if(section==Section.Folders && !searching) {
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                Row(Modifier.widthIn(max=440.dp).fillMaxWidth(.76f)){
                    listOf(false to "平铺列表",true to "按目录浏览").forEach { (value,name) ->
                        val selected=tree==value
                        Column(Modifier.weight(1f).height(48.dp).semantics { this.selected=selected;contentDescription=name }.clickable {
                            if(tree!=value) {
                                val first=catalog.folders[group]?.firstOrNull()
                                val next=if(value && first!=null) catalog.directories.values.find { first in it.tracks }?.path.orEmpty() else path
                                host.saveBrowser(value,next);group=""
                            }
                        },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                            Column(Modifier.width(IntrinsicSize.Max),horizontalAlignment=Alignment.CenterHorizontally){
                                Label(name,16,if(selected) ink else muted,selected,lines=1)
                                Spacer(Modifier.padding(top=5.dp).fillMaxWidth().height(2.dp).background(if(selected) ink else paper))
                            }
                        }
                    }
                }
            }
            if(tree || group.isEmpty()){
                val scroll=rememberScrollState()
                Row(Modifier.horizontalScroll(scroll).padding(horizontal=16.dp).heightIn(min=30.dp),verticalAlignment=Alignment.CenterVertically){
                    if(tree) generateSequence(dir){if(it.path.isEmpty()) null else catalog.directories[it.parent]}.toList().asReversed().forEachIndexed { i,node ->
                        if(i>0) Glyph(R.drawable.dls_right,12,muted)
                        Label(node.name,12,if(node==dir) ink else muted,modifier=Modifier.clickable { navigate(node.path) }.padding(3.dp))
                    } else { Label("本地音乐",12,muted);Glyph(R.drawable.dls_right,16,muted);Label("文件夹",12,muted) }
                }
                LaunchedEffect(path,scroll.maxValue){scroll.scrollTo(scroll.maxValue)}
                HorizontalDivider(color=line,thickness=Dp.Hairline)
            }
        }
        if(!state.environment.mediaPermission){Block("允许访问音乐库后，可浏览设备中的音频。");Control("允许访问音乐库",primary=true,run=host::requestMedia);if(catalog.tracks.isEmpty()) return@with}
        val rows=remember(catalog,state.library.playlists,state.library.favorites,prefs.librarySort,current?.id,section,group,searching,query,browser){items()}
        if(rows.isEmpty() && !searching) Block(state.library.error.ifEmpty { if(state.library.loading) "正在读取音乐库…" else "这里还没有音轨" })
        Rows(rows,"list/$section/$group/"+(if(tree) path else "")+"/"+searching)
    }

    private fun items():List<NativeRow> = with(ui) {
        val list=mutableListOf<NativeRow>()
        val index=catalog
        val userList=selectedList
        var selection:List<NativeAudio>?=null
        var entryIds:List<String> = emptyList()
        when {
            searching -> selection=if(query.isBlank()) emptyList() else index.search(query)
            section==Section.Folders && tree -> {
                val dir=index.nearest(path)
                for(child in dir.children.values.sortedWith(compareBy(naturalOrder){it.name})) list+=NativeRow(child.name,icon=R.drawable.dls_folder,meta="${child.total} 首",chevron=true){navigate(child.path)}
                if(dir.tracks.isNotEmpty()) selection=dir.tracks
            }
            section==Section.Playlists && group=="favorites" -> {
                val fav=state.library.favorites
                selection=index.tracks.filter { it.id in fav }
            }
            userList!=null -> {
                val ids=userList.trackIds
                val entries=userList.entryIds
                val found=ids.mapIndexedNotNull { i,id -> index.byId[id]?.let { it to entries.getOrNull(i).orEmpty() } }
                selection=found.map { it.first }; entryIds=found.map { it.second }
            }
            group.isNotEmpty() -> selection=when(section) { Section.Artists->index.artists[group]; Section.Albums->index.albums[group]; else ->index.folders[group] }.orEmpty()
            section==Section.Playlists -> {
                list += NativeRow("我的收藏", "${state.library.favorites.size} 首",
                    icon=R.drawable.dls_heart, chevron=true) { enterGroup("favorites") }
                lists.forEach { playlist ->
                    val ids = playlist.trackIds
                    val first = ids.firstOrNull()?.let(index.byId::get)
                    list += NativeRow(playlist.name, "${ids.size} 首", icon=R.drawable.dls_record_cover,
                        artwork=first, chevron=true) { enterGroup(playlist.id) }
                }
            }
            else -> {
                val groups=when(section) {Section.Artists->index.artists;Section.Albums->index.albums;else->index.folders}
                fun title(key:String,track:NativeAudio)=when(section) {Section.Artists->key;Section.Albums->track.album;else->track.folderName}
                for((key,ts) in groups.entries.sortedWith(compareBy(naturalOrder){title(it.key,it.value.first())})) {
                    val first=ts.first()
                    val icon=when(section) {Section.Artists->R.drawable.dls_headphones;Section.Albums->R.drawable.dls_disc;else->R.drawable.dls_folder}
                    val album = section == Section.Albums
                    list += NativeRow(title(key,first), if (album) first.albumArtist.ifEmpty { first.folderName.ifEmpty { first.artist } } + " · " + ts.size + " 首" else "",
                        icon, meta = if (album) "" else "${ts.size} 首", chevron = true, artwork = if (album) first else null) { enterGroup(key) }
                }
            }
        }
        selection?.let { raw ->
            val manual=userList!=null && !searching
            val ordered=if(manual) raw else index.sort(raw,prefs.librarySort)
            val title=if(!searching && section==Section.Folders && tree) "播放本层" else "播放全部"
            if(ordered.isNotEmpty() || manual) {
                val extra: (() ->Unit)?=when { manual -> {{editPlaylist(userList)}}; ordered.size>1 -> {{sort()}}; else -> null }
                list+=NativeRow("$title · ${ordered.size} 首",icon=R.drawable.dls_play,
                    extraIcon=if(manual) R.drawable.dls_edit else R.drawable.dls_sort,extraLabel=if(manual) "编辑歌单" else "曲目排序",extra=extra){play(ordered)}
            }
            val now=current?.id
            ordered.forEachIndexed { i,t ->
                val titleText=t.title
                list+=NativeRow(titleText,t.artist+" · "+clock(t.duration),if(now==t.id) R.drawable.dls_volume else 0,
                    number=i+1,extraIcon=R.drawable.dls_horizontal_more,extraLabel="更多操作："+titleText,active=now==t.id,
                    trackId=t.id,extra={trackMenu(t,ordered,i,if(manual) userList else null,entryIds.getOrNull(i))}){play(ordered,i)}
            }
        }
        list
    }
    private fun sort() = with(ui) {
        choose("曲目排序",LibrarySort.entries.map {it.label},prefs.librarySort.ordinal){host.sortOrder(LibrarySort.entries[it])}
    }
    private fun editPlaylist(playlist:PlayerPlaylist?) = with(ui) {
        fun rename()=input(if(playlist==null) "创建歌单" else "重命名歌单",playlist?.name.orEmpty()) { name ->
            if(name.length>60 || lists.any { it.name==name && it.id!=playlist?.id }) {
                host.error("名称过长或歌单已存在"); false
            } else { if(playlist==null) host.createPlaylist(name) else host.renamePlaylist(playlist.id.toLong(),name);true }
        }
        if(playlist==null) rename() else menu("编辑歌单",listOf("重命名歌单" to {rename()},"删除歌单" to {
            confirm("删除歌单","删除「"+playlist.name+"」及其中的歌单记录？音频文件会保留。"){
                host.deletePlaylist(playlist.id.toLong()){group=""}
            }
        }))
    }
    fun addToPlaylist(t:NativeAudio) = with(ui) {
        if(lists.isEmpty()) { input("创建歌单",""){ name ->
            if(name.length>60) false else { host.createPlaylist(name){host.error("歌单已创建，请选择歌单加入")};true }
        };return@with }
        menu("加入歌单",lists.map { l -> l.name to { host.addToPlaylist(l.id.toLong(),t.id.toLong()) } })
    }
    fun favoriteTitle(t:NativeAudio)=if(t.id in ui.state.library.favorites) "取消收藏" else "收藏音轨"
    private fun trackMenu(t:NativeAudio,order:List<NativeAudio>,i:Int,userList:PlayerPlaylist?,entry:String?)=with(ui) {
        val options=mutableListOf<Pair<String,()->Unit>>("立即播放" to {play(order,i)},"下一首播放" to {host.appendTrack(t.id.toLong(),true)},
            "加入播放队列" to {host.appendTrack(t.id.toLong(),false)},favoriteTitle(t) to {host.favorite(t.id)},"加入歌单" to {addToPlaylist(t)})
        if(userList!=null && entry!=null) options+="从当前歌单移除" to {host.removeFromPlaylist(userList.id.toLong(),entry)}
        menu(t.title,options)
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
        Label("长按曲目可拖动排序",12,muted,modifier=Modifier.padding(vertical=6.dp))
        val listState=rememberLazyListState()
        val reorder=rememberReorderableLazyListState(listState){from,to->
            val draft = drag ?: QueueReorder(host.uiModel.transport.value.entries, from.key as String)
            drag = draft.over(to.key as String)
        }
        val height=minOf(58*rows.size.coerceIn(1,10),(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp*.53f).toInt())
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
                        ListRow(NativeRow(t.title,t.artist,if(selected) R.drawable.dls_volume else 0,
                            extraIcon=R.drawable.dls_close,extraLabel="从队列移除 "+t.title,active=selected,number=i+1,identity=entry.itemId,
                            extra={host.removeQueueItem(entry.itemId.toLong())}){host.jumpTo(entry.itemId.toLong())})
                    }
                }
            }
        }
        TextButton(onClick={if(entries.isNotEmpty()) confirm("清空播放队列","清空当前队列中的 ${entries.size} 首音轨？",host::clearQueue)}) { Label("清空播放队列",15,danger) }
    }
}
