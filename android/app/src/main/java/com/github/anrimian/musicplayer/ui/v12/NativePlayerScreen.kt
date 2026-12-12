package com.github.anrimian.musicplayer.ui.v12

import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.ui.learning.LearningState
import com.google.android.material.dialog.MaterialAlertDialogBuilder

private val inSheet=compositionLocalOf { false }
internal data class Options(val title:String,val options:List<String>,val selected:Int?,val pick:(Int)->Unit)

internal class NativePlayerScreen(val host: PlayerV12Activity,saved: Bundle?) {
    private val restored=saved?.getStringArrayList("native.names").orEmpty().mapIndexedNotNull { i,name ->
        Page.entries.find { it.name.equals(name,true) }?.let { Destination(it,saved?.getStringArrayList("native.keys")?.getOrNull(i).orEmpty()) }
    }
    init {
        host.uiModel.restoreNavigation(if(restored.isNotEmpty() && !restored.first().page.sheet) PlayerNavigation(restored)
            else PlayerNavigation.start(host.isExternal,host.isFolderPlayer,host.restoresExternal))
    }
    val route get()=host.uiModel.navigation.value.current
    val external get()=host.isExternal
    val folderPlayer get()=host.isFolderPlayer
    private lateinit var uiState: State<PlayerUiState>
    private lateinit var playback: State<TransportState>
    private lateinit var subtitleState: State<LearningState>
    val state get()=uiState.value
    val prefs get()=state.prefs
    val catalog get()=state.library.catalog
    val transport get()=playback.value
    val learning get()=subtitleState.value
    val current get()=transport.current
    val sheet: Boolean @Composable get()=inSheet.current
    private lateinit var pageHolder: SaveableStateHolder
    lateinit var scrollHolder: SaveableStateHolder
    private var options by mutableStateOf<(() -> Options)?>(null)
    private val covers=object:LruCache<String,Bitmap>(8*1024*1024) { override fun sizeOf(key:String,value:Bitmap)=value.byteCount }
    private val absent=LruCache<String,Boolean>(256)
    private fun artworkKey(track:NativeAudio,size:Int,root:String,forWork:Boolean) =
        "${track.id}:${track.coverRevision}:${state.library.artworkRevision}:$size:$forWork:$root:${track.folderCover}:${track.workCover}"
    fun cachedArtwork(track:NativeAudio,size:Int,root:String,forWork:Boolean):Bitmap? =
        covers.get(artworkKey(track,size,root,forWork))
    suspend fun artwork(track:NativeAudio,size:Int,root:String,forWork:Boolean):Bitmap? {
        val key=artworkKey(track,size,root,forWork)
        covers.get(key)?.let { return it }
        if(absent.get(key)==true) return null
        val bitmap=host.artwork(track,size,root,forWork)
        if(bitmap==null) absent.put(key,true) else covers.put(key,bitmap)
        return bitmap
    }
    val library=NativeLibrary(this,saved)
    val study=NativeStudy(this,saved)
    val works=NativeWorks(this,saved)
    val settings=NativeSettings(this)
    var tab by mutableStateOf(PlayerTab.entries.find { it.name.equals(saved?.getString("native.tab"),true) }
        ?: if(external) PlayerTab.Lyrics else PlayerTab.Cover)
    fun save(out:Bundle) {
        out.putStringArrayList("native.names",ArrayList(host.uiModel.navigation.value.stack.map { it.page.name }))
        out.putStringArrayList("native.keys",ArrayList(host.uiModel.navigation.value.stack.map { it.key }))
        out.putString("native.tab",tab.name); library.save(out); study.save(out); works.save(out)
    }
    fun go(page:Page,key:String="") {
        val destination = Destination(page,key)
        if (page in setOf(Page.LyricSearch,Page.RestoreTrack) && route != destination && ::pageHolder.isInitialized)
            pageHolder.removeState(page.name+key)
        host.uiModel.go(destination)
    }
    fun back():Boolean {
        if(host.uiModel.pop()) return true
        if(route.page==Page.External && host.learning.canGoUp) { host.folderUp();return true }
        return route.page==Page.Library && library.back()
    }
    fun openPlayer(next:PlayerTab=PlayerTab.Cover){tab=next;go(Page.Player)}
    fun returnToLyrics(){tab=PlayerTab.Lyrics;host.uiModel.returnToLyrics()}
    fun select(section:Section) { library.select(section);host.uiModel.libraryRoot() }
    fun layoutChanged(mode: LayoutMode) {
        val section = library.section
        if (mode.visible(section) != section || host.uiModel.navigation.value.stack.any { it.page == Page.Works }) {
            select(mode.visible(null))
        }
    }
    fun play(tracks:List<NativeAudio>,index:Int=0,at:Long?=null) {
        if(index in tracks.indices) host.playTracks(tracks.map { it.id.toLong() },index,at){openPlayer()}
    }
    fun choose(title:String,labels:List<String>,selected:Int,run:(Int)->Unit) { choose { Options(title,labels,selected,run) } }
    fun choose(content: () -> Options) { options = content }
    fun menu(title:String,items:List<Pair<String,()->Unit>>) { choose { Options(title,items.map { it.first },null){items[it].second()} } }
    fun confirm(title:String,detail:String,run:()->Unit) {
        MaterialAlertDialogBuilder(host.dialogContext()).setTitle(title).setMessage(detail)
            .setPositiveButton("确认"){_,_->run()}.setNegativeButton("取消",null).show()
    }
    fun input(title:String,value:String,commit:(String)->Boolean) {
        val field=android.widget.EditText(host.dialogContext()).apply { setSingleLine();setText(value);selectAll();hint=title }
        val dialog=MaterialAlertDialogBuilder(host.dialogContext()).setTitle(title).setView(field).setNegativeButton("取消",null).setPositiveButton("保存",null).create()
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            val name=field.text.toString().trim()
            if(name.isEmpty()) field.error="请填写名称" else if(commit(name)) dialog.dismiss()
        } };dialog.show()
    }

    @Composable fun Content() {
        val navigation by host.uiModel.navigation.collectAsState()
        uiState=host.uiModel.state.collectAsState();playback=host.uiModel.transport.collectAsState();subtitleState=host.learningFlow.collectAsState()
        LyricsWindowFlag(prefs.keepScreenOn, navigation.current.page, tab, transport.playing)
        scrollHolder=rememberSaveableStateHolder()
        val dark=prefs.theme.dark(state.environment.systemDark)
        val colors=if(dark) darkColorScheme(primary=Color(0xff46d994),surface=Color(0xff151719),onSurface=Color(0xffedf0f2),
            onSurfaceVariant=Color(0xffa0a7ad),outlineVariant=Color(0xff2c3034),error=Color(0xfff59199)) else lightColorScheme(primary=Color(0xff00884e),
            surface=Color.White,onSurface=Color(0xff202427),onSurfaceVariant=Color(0xff656c72),outlineVariant=Color(0xffe9ebed),error=Color(0xffbf303b))
        pageHolder=rememberSaveableStateHolder()
        MaterialTheme(colorScheme=colors) {
            val base=navigation.base
            Column(Modifier.fillMaxSize().background(paper).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                Column(Modifier.fillMaxWidth().weight(1f)) {
                    pageHolder.SaveableStateProvider(base.page.name+base.key) { Draw(base) }
                }
                if(current!=null && (base.page==Page.External || !external && base.page !in setOf(Page.Player,Page.LyricSearch,Page.RestoreReview,Page.RestoreTrack))) Mini()
                if(!external && base.page in profilePages) Navigation()
            }
            val visible=navigation.current
            if(visible.page.sheet) Sheet({back()}) {
                CompositionLocalProvider(inSheet provides true) { pageHolder.SaveableStateProvider(visible.page.name+visible.key){ Draw(visible) } }
            }
            settings.SleepDialog()
            options?.invoke()?.let { o -> Sheet({options=null}) {
                Row(verticalAlignment=Alignment.CenterVertically){ Label(o.title,17,bold=true,modifier=Modifier.weight(1f));Tool(R.drawable.dls_close,"关闭面板"){options=null} }
                LazyColumn {
                    itemsIndexed(o.options) { index,title ->
                        Row(Modifier.fillMaxWidth()
                            .semantics { contentDescription=title; if(o.selected!=null) selected=index==o.selected }
                            .clickable { options=null; o.pick(index) }
                            .heightIn(min=48.dp).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                            val icon = when (title) {
                                "作品库" -> R.drawable.dls_library
                                "手选音频文件夹" -> R.drawable.dls_folder
                                "加入歌单", "加入播放队列" -> R.drawable.dls_queue
                                "收藏音轨", "取消收藏" -> R.drawable.dls_heart
                                "本曲字幕" -> R.drawable.dls_book
                                else -> null
                            }
                            if (icon!=null && o.selected==null) { Glyph(icon,17); Spacer(Modifier.width(10.dp)) }
                            Label(title,14,modifier=Modifier.weight(1f))
                            if (o.selected!=null) {
                                val circle=RoundedCornerShape(50)
                                Spacer(Modifier.size(16.dp).background(if(index==o.selected) green else paper,circle)
                                    .border(1.dp,if(index==o.selected) green else muted,circle))
                            }
                        }
                    }
                }
            } }
        }
    }
    @Composable private fun LyricsWindowFlag(enabled: Boolean, page: Page, tab: PlayerTab, playing: Boolean) {
        DisposableEffect(enabled, page, tab, playing) {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            fun update() {
                val resumed = host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                if (keepLyricsScreenOn(enabled, page, tab, playing, resumed)) host.window.addFlags(flag)
                else host.window.clearFlags(flag)
            }
            val observer = LifecycleEventObserver { _, _ -> update() }
            host.lifecycle.addObserver(observer)
            update()
            onDispose {
                host.lifecycle.removeObserver(observer)
                host.window.clearFlags(flag)
            }
        }
    }

    @Composable private fun Draw(dest:Destination) {
        when(dest.page) {
            Page.VoiceRoots -> works.Roots()
            Page.Library -> library.Show()
            Page.External -> library.External()
            Page.Queue -> library.Queue()
            Page.Player -> Player()
            Page.Practice,Page.Marks -> study.Show(dest.page)
            Page.Works,Page.Work -> works.Show(dest)
            Page.LyricSearch -> DialogueSearchPage(dest.key)
            Page.RestoreReview,Page.RestoreTrack -> RestorePage(dest)
            else -> settings.Show(dest)
        }
    }
    @Composable private fun Mini() {
        val t=current ?: return
        Progress()
        Row(Modifier.fillMaxWidth().heightIn(min=54.dp).padding(start=16.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f)
                .semantics { contentDescription=t.title+"，"+t.artist }
                .clickable { openPlayer(if(external) PlayerTab.Lyrics else PlayerTab.Cover) },verticalAlignment=Alignment.CenterVertically) {
                Cover(t,96,Modifier.size(34.dp));Column(Modifier.padding(start=10.dp)) { Label(t.title,13,bold=true,lines=1);Label(t.artist,11,muted,lines=1) }
            }
            Tool(if(transport.playing) R.drawable.dls_pause else R.drawable.dls_play,if(transport.playing) "暂停" else "播放",run=host::togglePlayback)
            if(folderPlayer) Tool(R.drawable.dls_next,"下一首"){host.skipTrack(false)} else Tool(R.drawable.dls_queue,"打开播放队列"){go(Page.Queue)}
        }
    }
    @Composable private fun Progress(){
        val ms by host.uiModel.position.collectAsState()
        Box(Modifier.fillMaxWidth().height(2.dp).background(line)){ Spacer(Modifier.fillMaxHeight().fillMaxWidth((ms.toFloat()/transport.duration.coerceAtLeast(1)).coerceIn(0f,1f)).background(green)) }
    }
    @Composable private fun Navigation() {
        HorizontalDivider(color=line,thickness=Dp.Hairline)
        Row { prefs.layoutMode.sections.forEach { section ->
            val selected=library.section==section
            Column(Modifier.weight(1f).heightIn(min=50.dp).semantics {
                contentDescription=section.title;this.selected=selected
            }.clickable { select(section) },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Glyph(section.icon,21,if(selected) green else muted);Label(section.title,11,if(selected) green else muted)
            }
        } }
    }
    companion object { private val profilePages=setOf(Page.Library,Page.Settings,Page.About,Page.Playback,Page.Subtitles,
        Page.Appearance,Page.Files,Page.VoiceRoots,Page.Marks,Page.Licenses,Page.Notices,Page.License) }
}
