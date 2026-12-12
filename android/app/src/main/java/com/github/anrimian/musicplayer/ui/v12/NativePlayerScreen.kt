package com.github.anrimian.musicplayer.ui.v12

import android.graphics.Bitmap
import android.os.Bundle
import android.util.LruCache
import android.view.WindowManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.Bookshelf
import com.github.anrimian.musicplayer.core.library.ListeningPlan
import com.github.anrimian.musicplayer.ui.learning.LearningState

private val LocalInSheet=compositionLocalOf { false }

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
    private lateinit var shelfState: State<Bookshelf>
    val shelf get() = shelfState.value

    fun edition(track: AudioTrack): ListeningPlan? {
        return shelf.locate(catalog.visibleId(track.id))
    }

    fun subtitle(track: AudioTrack): String {
        val plan = edition(track)
        if (plan != null) return listOf(plan.entry.work.name, plan.edition)
            .filter(String::isNotBlank).joinToString(" · ")
        return track.artist.takeUnless { it.isBlank() || it == "未知艺术家" }
            ?: track.album.ifBlank { track.folderName.ifBlank { "本地音频" } }
    }

    private lateinit var subtitleState: State<LearningState>
    val state get()=uiState.value
    val prefs get()=state.prefs
    val catalog get()=state.library.catalog
    val transport get()=playback.value
    val learning get()=subtitleState.value
    val current get()=transport.current
    val sheet: Boolean @Composable get()=LocalInSheet.current
    private lateinit var pageHolder: SaveableStateHolder
    lateinit var scrollHolder: SaveableStateHolder
    private var options by mutableStateOf<(() -> Options)?>(null)
    private val covers=object:LruCache<String,Bitmap>(8*1024*1024) { override fun sizeOf(key:String,value:Bitmap)=value.byteCount }
    private val absent=LruCache<String,Boolean>(256)
    private fun artworkKey(track:AudioTrack,size:Int,root:String,forWork:Boolean) =
        "${track.id}:${track.coverRevision}:${state.library.artworkRevision}:$size:$forWork:$root:${track.folderCover}:${track.workCover}"
    fun cachedArtwork(track:AudioTrack,size:Int,root:String,forWork:Boolean):Bitmap? =
        covers.get(artworkKey(track,size,root,forWork))
    suspend fun artwork(track:AudioTrack,size:Int,root:String,forWork:Boolean):Bitmap? {
        val key=artworkKey(track,size,root,forWork)
        covers.get(key)?.let { return it }
        if(absent.get(key)==true) return null
        val bitmap=host.artwork(track,size,root,forWork)
        if(bitmap==null) absent.put(key,true) else covers.put(key,bitmap)
        return bitmap
    }
    // The shelf card or the selected edition can host the queue controls directly.
    var featuredTrack by mutableStateOf<String?>(null)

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
        if ((route.page == Page.Works || (route.page == Page.Library && library.section == Section.Works))
            && works.dismissSearch()) return true
        if(host.uiModel.pop()) return true
        if(route.page==Page.External && host.learning.canGoUp) { host.folderUp();return true }
        if (route.page != Page.Library) return false
        if (library.back()) return true
        val start = prefs.layoutMode.sections.first()
        if (library.section == start) return false
        select(start)
        return true
    }
    fun openPlayer(next:PlayerTab=PlayerTab.Cover){tab=next;go(Page.Player)}
    fun returnToLyrics(){tab=PlayerTab.Lyrics;host.uiModel.returnToLyrics()}
    fun select(section: Section) {
        if (library.section == Section.Works) works.dismissSearch()
        library.select(section)
        host.uiModel.libraryRoot()
    }
    fun layoutChanged(mode: LayoutMode) {
        val section = library.section
        if (mode.visible(section) != section || host.uiModel.navigation.value.stack.any { it.page == Page.Works }) {
            select(mode.visible(null))
        }
    }
    fun play(tracks:List<AudioTrack>,index:Int=0,at:Long?=null) {
        if(index in tracks.indices) host.playTracks(tracks.map { it.id.toLong() },index,at){openPlayer()}
    }
    fun choose(title: String, labels: List<String>, selected: Int, run: (Int) -> Unit) {
        val choices = Options(title, labels, selected, run)
        choose { choices }
    }

    fun choose(content: () -> Options) { options = content }

    fun menu(title: String, items: List<SheetAction>) {
        val actions = Options(title, items)
        choose { actions }
    }
    val prompts = PlayerPrompts()

    fun confirm(
        title: String, detail: String, action: String = "确认", destructive: Boolean = false, run: () -> Unit
    ) = prompts.confirm(title, detail, action, destructive) { run() }

    @Composable fun Content() {
        val navigation by host.uiModel.navigation.collectAsState()
        uiState=host.uiModel.state.collectAsState();playback=host.uiModel.transport.collectAsState();subtitleState=host.learningFlow.collectAsState()
        shelfState = host.uiModel.shelf.collectAsState()
        LyricsWindowFlag(prefs.keepScreenOn, navigation.current.page, tab, transport.playing)
        scrollHolder=rememberSaveableStateHolder()
        val dark=prefs.theme.dark(state.environment.systemDark)
        val colors = if (dark) Night else Day
        pageHolder=rememberSaveableStateHolder()
        MaterialTheme(colorScheme=colors) {
            val base=navigation.base
            Column(Modifier.fillMaxSize().background(paper).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                Column(Modifier.fillMaxWidth().weight(1f)) {
                    pageHolder.SaveableStateProvider(base.page.name + base.key) { Draw(base, navigation.beforeBase) }
                }
                val onShelf = base.page == Page.Works ||
                    (base.page == Page.Library && library.section == Section.Works)
                val search = (onShelf && works.searching) || (base.page == Page.Library && library.searching)
                val combined = (onShelf || base.page == Page.Work) && featuredTrack != null && featuredTrack == current?.id
                if (!search && !combined && current != null && (base.page == Page.External || !external &&
                    base.page in setOf(Page.Library, Page.Works, Page.Work, Page.Marks))) Mini()
                if (!search && !external && base.page == Page.Library) Navigation()
            }
            val visible=navigation.current
            if(visible.page.sheet) Sheet({back()}) {
                CompositionLocalProvider(LocalInSheet provides true) { pageHolder.SaveableStateProvider(visible.page.name+visible.key){ Draw(visible) } }
            }
            settings.SleepDialog()
            prompts.Show()
            options?.invoke()?.let { sheet -> OptionsSheet(sheet) { options = null } }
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

    @Composable private fun Draw(dest: Destination, previous: Page? = null) {
        when(dest.page) {
            Page.VoiceRoots -> works.Roots()
            Page.Library -> library.Show()
            Page.External -> library.External()
            Page.Queue -> library.Queue()
            Page.Player -> Player()
            Page.Practice,Page.Marks -> study.Show(dest.page)
            Page.Works,Page.Work -> works.Show(dest)
            Page.LyricSearch -> DialogueSearchPage(dest.key, previous)
            Page.RestoreReview,Page.RestoreTrack -> RestorePage(dest)
            else -> settings.Show(dest)
        }
    }
    @Composable private fun Mini() {
        val track = current ?: return
        val detail = subtitle(track)
        val active = transport.playing
        val shape = RoundedCornerShape(17.dp)
        Column(Modifier.padding(horizontal = 12.dp, vertical = 5.dp).clip(shape).background(panel)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 60.dp)
                    .semantics { contentDescription = "打开播放器，" + track.title + "，" + detail }
                    .clickable(role = Role.Button) { openPlayer(tab) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Cover(track, 136, Modifier.size(42.dp), radius = 10.dp)
                    Column(Modifier.padding(start = 12.dp, end = 4.dp)) {
                        val work = edition(track)
                        Label(work?.entry?.work?.name ?: track.title, 14, bold = true, lines = 1)
                        val secondary = if (work == null) detail else
                            listOf(track.title, work.edition).filter(String::isNotBlank).joinToString(" · ")
                        Label(secondary, 12, color = muted, lines = 1)
                    }
                }
                Tool(if (active) R.drawable.dls_pause else R.drawable.dls_play_solid,
                    if (active) "暂停" else "播放", run = host::togglePlayback)
                if (folderPlayer) Tool(R.drawable.dls_next, "下一首") { host.skipTrack(false) }
                else Tool(R.drawable.dls_queue, "打开播放队列") { go(Page.Queue) }
            }
            Progress()
        }
    }

    @Composable private fun Progress() {
        val position by host.uiModel.position.collectAsState()
        val fraction = (position.toFloat() / transport.duration.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(2.dp).background(line)) {
            Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(green))
        }
    }

    @Composable private fun Navigation() {
        Row(Modifier.selectableGroup().fillMaxWidth().padding(horizontal = 6.dp)) {
            prefs.layoutMode.sections.forEach { section ->
                val checked = library.section == section
                val tint = if (checked) green else muted
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .semantics { contentDescription = section.title }
                        .selectable(checked, role = Role.Tab) { select(section) }
                        .heightIn(min = 68.dp).padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Box(Modifier.size(54.dp, 31.dp).background(
                        if (checked) accentPanel else Color.Transparent, RoundedCornerShape(50)
                    ), contentAlignment = Alignment.Center) { Glyph(section.icon, 22, tint) }
                    Label(section.title, 12, color = tint, bold = checked, modifier = Modifier.padding(top = 2.dp), lines = 1)
                }
            }
        }
    }
}
