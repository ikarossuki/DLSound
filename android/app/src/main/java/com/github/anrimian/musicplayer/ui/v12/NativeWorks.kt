package com.github.anrimian.musicplayer.ui.v12

import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.Bookshelf
import com.github.anrimian.musicplayer.core.library.GroupWorksBy
import com.github.anrimian.musicplayer.core.library.ListeningPlan
import com.github.anrimian.musicplayer.core.library.ShelfGroup
import com.github.anrimian.musicplayer.core.library.ShelfWork
import com.github.anrimian.musicplayer.core.library.VoiceWorks
import com.github.anrimian.musicplayer.core.library.Work
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class NativeWorks(private val ui: NativePlayerScreen, saved: Bundle?) {
    private var grouping by mutableStateOf(
        GroupWorksBy.entries.find { it.name == saved?.getString("native.workGroup") } ?: GroupWorksBy.TITLE
    )
    private var query by mutableStateOf(saved?.getString("native.workQuery").orEmpty())
    var searching by mutableStateOf(saved?.getBoolean("native.workSearch") == true || query.isNotEmpty())
        private set
    private var editing by mutableStateOf<Work?>(null)
    private var creating by mutableStateOf(false)

    fun save(out: Bundle) {
        out.putString("native.workGroup", grouping.name)
        out.putString("native.workQuery", query)
        out.putBoolean("native.workSearch", searching)
    }

    fun dismissSearch(): Boolean {
        if (!searching) return false
        searching = false
        query = ""
        return true
    }

    @Composable fun Roots() = with(ui) {
        val roots = state.library.roots
        Header("音声根目录", "返回上一页") {
            if (roots.entries.isNotEmpty()) {
                Tool(R.drawable.dls_refresh, "刷新扫描", enabled = !roots.scanning, run = host::refreshVoiceRoots)
                Tool(R.drawable.dls_add, "添加音声根目录", run = host::pickVoiceRoot)
            }
        }
        Block(if (roots.scanning) "正在扫描授权目录…" else
            "会读取所选目录和子目录里的音频，包括带 .nomedia 的目录。移除授权会保留原文件和收听记录。")
        if (roots.entries.isEmpty()) Control("选择音声根目录", Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
            true, icon = R.drawable.dls_folder, run = host::pickVoiceRoot)
        Rows(roots.entries.map { root ->
            val path = runCatching { android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(root.uri)) }
                .getOrDefault(root.uri)
            NativeRow(root.name, root.error.ifEmpty { path }, R.drawable.dls_folder,
                titleLines = 2, detailLines = Int.MAX_VALUE,
                extraIcon = R.drawable.ic_delete_outline, extraLabel = "移除 " + root.name,
                extra = {
                    confirm("移除音声根目录", "移除「" + root.name + "」？原文件和收听记录会保留。", "移除", destructive = true) {
                        host.removeVoiceRoot(root.uri)
                    }
                }) {
                if (root.error.isBlank()) host.error(path) else host.pickVoiceRoot()
            }
        }, "voice-roots")
    }

    @Composable fun Show(dest: Destination) = with(ui) {
        editing?.let { Editor(it) }
        if (dest.page == Page.Work) {
            Detail(dest.key)
            return@with
        }
        if (searching) {
            SearchHeader(query, "标题、RJ、声优或社团", "搜索作品", { query = it }) { dismissSearch() }
        } else {
            Header("作品库", if (dest.page == Page.Library) null else "返回文件夹") {
                if (shelf.entries.isNotEmpty()) Tool(R.drawable.dls_search, "搜索作品") { searching = true }
                Tool(R.drawable.dls_add, "添加作品") {
                    menu("添加作品", buildList {
                        add(SheetAction("选择音声目录", R.drawable.dls_folder, host::pickVoiceRoot))
                        if (catalog.tracks.isNotEmpty()) add(SheetAction("指定作品根目录", R.drawable.dls_library) { designate() })
                        if (state.library.roots.entries.isNotEmpty()) add(SheetAction("管理音声根目录", R.drawable.dls_settings) { go(Page.VoiceRoots) })
                    })
                }
            }
        }
        if (state.library.loading || shelf === Bookshelf.Empty) {
            Block("正在读取作品库…")
        } else if (shelf.entries.isEmpty()) {
            EmptyLibrary()
        } else {
            Collection()
        }
    }

    private fun designate() = with(ui) {
        val dirs = catalog.directories.values.filter { it.path.isNotEmpty() }
            .sortedWith(compareBy(catalog.naturalOrder) { it.path })
        if (dirs.isEmpty()) host.error("请先选择音声目录")
        else choose("指定作品根目录", dirs.map { it.path }, -1) { index ->
            val path = dirs[index].path
            creating = true
            editing = shelf.entries[path]?.work ?: VoiceWorks.work(path)
        }
    }

    @Composable private fun EmptyLibrary() = with(ui) {
        if (state.library.roots.scanning) {
            Block("正在扫描音声目录…")
            return@with
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(88.dp).background(accentPanel, RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center) { Glyph(R.drawable.dls_library, 40, green) }
            Spacer(Modifier.height(24.dp))
            Label("把第一部作品放进来", 20, bold = true)
            Spacer(Modifier.height(8.dp))
            Label("选择存放音声的文件夹，封面和音轨会按作品整理。文件始终留在原处。", 15, color = muted)
            Spacer(Modifier.height(24.dp))
            Control("选择音声目录", Modifier.fillMaxWidth(), true, icon = R.drawable.dls_folder, run = host::pickVoiceRoot)
            if (catalog.tracks.isNotEmpty()) TextButton(onClick = { designate() }) { Label("从曲库指定作品", 14, color = green) }
            if (state.library.roots.entries.isNotEmpty()) TextButton(onClick = { go(Page.VoiceRoots) }) { Label("管理音声根目录", 14, color = green) }
        }
    }

    @Composable private fun Collection() = with(ui) {
        val book = shelf
        val term = query
        val mode = if (searching) GroupWorksBy.TITLE else grouping
        val groups by produceState<List<ShelfGroup>?>(null, book, term, mode) {
            value = withContext(Dispatchers.Default) { book.sections(term, mode) }
        }
        val list = rememberLazyGridState()
        val rows = groups ?: return@with
        if (searching) {
            SearchResults(rows)
            return@with
        }
        val plan = latestPlan(book.trackIds)
        val scope = rememberCoroutineScope()
        val threshold = with(LocalDensity.current) { 48.dp.roundToPx() }
        val atTop by remember(list, threshold) {
            derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < threshold }
        }
        val window = windowSizeDp()
        val short = window.width >= 590.dp && window.height < 520.dp
        val split = short && plan != null
        val sharedId = current?.takeIf {
            plan != null && (split || atTop) && edition(it)?.track?.id == plan.track.id
        }?.id
        InlineTransport(sharedId)
        val labels = listOf("全部 · " + book.entries.size, "声优", "社团")
        val resume: () -> Unit = { if (plan != null) scope.launch { resumePlan(plan) } }
        Row(Modifier.fillMaxSize()) {
            if (split) {
                Box(Modifier.weight(.95f).fillMaxHeight().padding(start = 20.dp)
                    .verticalScroll(rememberScrollState())) {
                    ContinueCard(plan, resume)
                }
            }
            LazyVerticalGrid(
                modifier = Modifier.weight(1.05f), state = list,
                columns = GridCells.Adaptive(if (short) 260.dp else 128.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 14.dp)
            ) {
                // Keep a stable first item when the asynchronous history query completes.
                // Otherwise the grid anchors the old first item and hides the new card above it.
                item(key = "opening", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (plan != null && !split) ContinueCard(plan, resume)
                        Segments(labels, mode.ordinal, Modifier.fillMaxWidth()) { index ->
                            grouping = GroupWorksBy.entries[index]
                        }
                    }
                }
                rows.forEach { group ->
                    if (mode != GroupWorksBy.TITLE) item(key = "label/" + group.title, span = { GridItemSpan(maxLineSpan) }) {
                        val name = group.title.ifEmpty { "未填写" + labels[mode.ordinal] }
                        Label(name + " · " + group.works.size + " 部", 16, bold = true,
                            modifier = Modifier.semantics { heading() }.padding(top = 4.dp))
                    }
                    items(group.works, key = { "${group.title.length}:${group.title}${it.work.key}" }) {
                        if (short) WorkRow(it) else WorkCard(it)
                    }
                }
            }
        }
    }

    @Composable private fun SearchResults(groups: List<ShelfGroup>) = with(ui) {
        // A search is a flat set even if a performer is credited under several names.
        val entries = groups.singleOrNull()?.works.orEmpty()
        if (entries.isEmpty()) {
            Block("没有匹配的作品")
            return@with
        }
        val scroll = rememberLazyListState()
        LaunchedEffect(query) { scroll.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxWidth(), state = scroll, contentPadding = PaddingValues(horizontal = 20.dp)) {
            items(entries.size, key = { entries[it].work.key }) { index ->
                WorkRow(entries[index])
            }
        }
    }

    @Composable private fun WorkRow(entry: ShelfWork) = with(ui) {
        val work = entry.work
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .clickable { go(Page.Work, work.key) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            WorkCover(entry.cover, work.key, Modifier.size(68.dp, 58.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Label(work.name, 16, bold = true, lines = 2)
                val detail = listOf(entry.credits, entry.number).filter(String::isNotBlank).joinToString(" · ")
                if (detail.isNotBlank()) Label(detail, 13, color = muted, lines = 1)
            }
            Glyph(R.drawable.dls_right, 16, muted)
        }
    }

    @Composable private fun latestPlan(ids: List<Long>): ListeningPlan? = with(ui) {
        val book = shelf
        val plan by produceState<ListeningPlan?>(null, ids, book, current?.id, transport.playing) {
            value = position(ids)
        }
        plan
    }

    private suspend fun position(ids: List<Long>): ListeningPlan? = with(ui) {
        try {
            shelf.resume(host.workPosition(ids))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            host.error("续听进度读取失败")
            null
        }
    }

    private suspend fun resumePlan(visible: ListeningPlan) = with(ui) {
        val live = current?.let(::edition)
        if (live?.track?.id == visible.track.id) {
            if (!transport.playing && !transport.preparing) host.togglePlayback()
            openPlayer(tab)
            return@with
        }
        // The card may have been on screen while another track was playing.
        val fresh = position(visible.queue.map { it.id.toLong() }) ?: visible
        play(fresh.queue, fresh.index, fresh.positionMs)
    }

    /** Keep one set of controls while the current version's own play action is on screen. */
    @Composable private fun InlineTransport(trackId: String?) = with(ui) {
        DisposableEffect(trackId) {
            featuredTrack = trackId
            onDispose { if (featuredTrack == trackId) featuredTrack = null }
        }
    }

    @Composable private fun Detail(key: String) = with(ui) {
        val entry = shelf.entries[key]
        Header("作品详情", "返回作品列表") {
            if (entry != null) Tool(R.drawable.dls_edit, "编辑作品信息") {
                creating = false
                editing = entry.work
            }
        }
        if (entry == null) {
            Block(if (state.library.loading || shelf === Bookshelf.Empty)
                "正在读取作品…" else "作品已移除")
            return@with
        }
        val work = entry.work
        val tracks = entry.tracks
        val ids = remember(tracks) { tracks.map { it.id.toLong() } }
        val plan = androidx.compose.runtime.key(ids) { latestPlan(ids) }
        val scope = rememberCoroutineScope()
        val window = windowSizeDp()
        val split = window.width >= 590.dp && window.height < 520.dp
        val list = rememberLazyListState()
        val actionVisible by remember(list) {
            derivedStateOf {
                val viewport = list.layoutInfo
                viewport.visibleItemsInfo.any { item ->
                    item.key == "transport" && item.offset >= viewport.viewportStartOffset &&
                        item.offset + item.size <= viewport.viewportEndOffset
                }
            }
        }
        val shared = current?.takeIf {
            plan != null && actionVisible && edition(it)?.track?.id == plan.track.id
        }
        InlineTransport(shared?.id)
        val openCurrent = if (shared == null) Modifier else Modifier
            .clip(RoundedCornerShape(15.dp))
            .semantics { contentDescription = "打开播放器，" + shared.title + "，" + work.name }
            .clickable(role = Role.Button) { openPlayer(tab) }
        Row(Modifier.fillMaxSize()) {
            if (split) {
                Row(Modifier.weight(.95f).padding(start = 20.dp, top = 4.dp).verticalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically) {
                    WorkCover(entry.cover, key, Modifier.size(102.dp).then(openCurrent))
                    Column(Modifier.padding(start = 14.dp)) { Credits(entry, small = true) }
                }
            }
            LazyColumn(Modifier.weight(1.05f), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                if (!split) item(key = "artwork") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        WorkCover(entry.cover, key, Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1.6f).then(openCurrent))
                    }
                    Credits(entry)
                }
                if (tracks.isEmpty()) {
                    item {
                        Label("没有可读的音轨。请检查存储设备与目录授权。", 15, color = muted, modifier = Modifier.padding(vertical = 12.dp))
                        Control("重新关联作品目录", Modifier.fillMaxWidth(), true) { relink(work) }
                    }
                    return@LazyColumn
                }
                item(key = "playback") {
                    if (!split) Spacer(Modifier.height(12.dp))
                    if (entry.editions.size > 1) Editions(entry)
                    Spacer(Modifier.height(6.dp))
                }
                item(key = "transport") {
                    val active = plan != null && transport.playing && current?.let(::edition)?.track?.id == plan.track.id
                    val action = when {
                        plan == null -> "从第一轨开始"
                        active -> "打开播放器"
                        else -> "继续收听 · " + clock(plan.positionMs)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Control(action, Modifier.weight(1f), true,
                            icon = if (active) R.drawable.dls_volume else R.drawable.dls_play_solid) {
                            if (plan == null) play(tracks, 0, 0) else scope.launch { resumePlan(plan) }
                        }
                        if (shared != null) {
                            Spacer(Modifier.width(6.dp))
                            if (active) Tool(R.drawable.dls_pause, "暂停", run = host::togglePlayback)
                            Tool(R.drawable.dls_queue, "打开播放队列") { go(Page.Queue) }
                        }
                    }
                }
                item(key = "summary") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 50.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val total = clock(tracks.sumOf { it.duration })
                        Label("${tracks.size} 首 · $total", 14, color = muted, modifier = Modifier.weight(1f), lines = 1)
                        if (plan != null) TextButton(onClick = { play(tracks, 0, 0) }) { Label("从头播放", 14, color = green, bold = true) }
                    }
                }
                itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                    val playing = current?.let(::edition)?.track?.id == track.id
                    val time = if (plan?.track?.id == track.id && !transport.playing)
                        "上次听到 " + clock(plan.positionMs) + " · " + clock(track.duration)
                    else clock(track.duration)
                    ListRow(NativeRow(track.title, time, if (playing) R.drawable.dls_volume else 0,
                        number = index + 1, active = playing, trackId = track.id, titleLines = 2,
                        extraIcon = R.drawable.dls_horizontal_more, extraLabel = "更多操作：" + track.title,
                        extra = { library.trackMenu(track, tracks, index, null, null) }) { play(tracks, index) })
                }
            }
        }
    }

    @Composable private fun Credits(entry: ShelfWork, small: Boolean = false) {
        val work = entry.work
        Label(work.name, if (small) 19 else 23, bold = true, modifier = Modifier.semantics { heading() }.padding(top = 6.dp))
        if (work.actor.isNotBlank()) Label("声优  " + work.actor, 14, color = muted, modifier = Modifier.padding(top = 4.dp))
        val info = listOf(work.circle.takeIf(String::isNotBlank)?.let { "社团  $it" }.orEmpty(), entry.number)
            .filter(String::isNotBlank).joinToString(if (small) "\n" else "   ·   ")
        if (info.isNotEmpty()) Label(info, 14, color = muted, modifier = Modifier.padding(top = 2.dp))
    }

    @Composable private fun Editions(entry: ShelfWork) = with(ui) {
        val names = entry.editions.keys.toList()
        val labels = names.map { it.ifEmpty { "根目录音轨" } }
        val selected = names.indexOf(entry.selected)
        val chooseEdition: (Int) -> Unit = { index ->
            host.saveWork(entry.work.copy(version = names[index]))
        }
        if (names.size <= 3 && labels.all { it.length <= 6 }) {
            Segments(labels, selected, Modifier.fillMaxWidth(), chooseEdition)
        } else Choice("偏好版本", labels.getOrNull(selected).orEmpty()) {
            choose("偏好版本", labels, selected, chooseEdition)
        }
    }

    @Composable private fun Editor(work: Work) = with(ui) {
        var name by rememberSaveable(work.key) { mutableStateOf(work.name) }
        var actor by rememberSaveable(work.key) { mutableStateOf(work.actor) }
        var circle by rememberSaveable(work.key) { mutableStateOf(work.circle) }
        EditorDialog(
            title = if (creating) "指定作品根目录" else "编辑作品信息",
            dismiss = { editing = null }, action = "保存作品", enabled = name.isNotBlank(),
            confirm = {
                val updated = work.copy(name = name.trim(), actor = actor.trim(), circle = circle.trim())
                if (host.saveWork(updated)) {
                    editing = null
                    if (creating) go(Page.Work, work.key)
                }
            }
        ) {
            OutlinedTextField(name, { name = it }, label = { Text("作品名") }, maxLines = 3,
                isError = name.isBlank(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(actor, { actor = it }, label = { Text("声优") }, maxLines = 3,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(circle, { circle = it }, label = { Text("社团") }, maxLines = 2,
                modifier = Modifier.fillMaxWidth())
            Label(work.key, 13, color = muted)
            if (!creating && state.study.works.any { it.key == work.key }) {
                TextButton(onClick = { relink(work) }) { Label("重新关联作品目录", 14, color = green) }
            }
        }
    }

    private fun relink(work: Work) = with(ui) {
        val dirs = catalog.directories.values
            .filter { it.path.isNotEmpty() && it.path != work.key && !it.path.startsWith(work.key + "/") }
            .sortedWith(compareBy(catalog.naturalOrder) { it.path })
        if (dirs.isEmpty()) {
            host.error("没有可关联的目录")
            return@with
        }
        choose("重新关联作品目录", dirs.map { it.path }, -1) { index ->
            val destination = dirs[index].path
            confirm("确认关联", "将「${work.name}」关联到 $destination？", "关联") {
                host.moveWork(work.key, destination) {
                    editing = null
                    back()
                    go(Page.Work, destination)
                }
            }
        }
    }
}
