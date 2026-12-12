package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.subtitles.CueKind
import com.github.anrimian.musicplayer.core.subtitles.RenderedCue
import com.github.anrimian.musicplayer.core.subtitles.SubtitleMode
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@Composable internal fun NativePlayerScreen.Player() {
    val tabs = PlayerTab.entries
    val pager = rememberPagerState(initialPage = tab.ordinal) { tabs.size }
    val scope = rememberCoroutineScope()
    val track = current
    LaunchedEffect(tab) { if (pager.currentPage != tab.ordinal) pager.scrollToPage(tab.ordinal) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { tab = tabs[it] }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val collapse = when {
            folderPlayer -> "返回音频文件夹"
            external -> "返回文件管理器"
            else -> "收起播放器，返回上一页"
        }
        Tool(R.drawable.dls_down, collapse) { if (!back()) host.finish() }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Segments(tabs.map { it.title }, tab.ordinal, Modifier.widthIn(max = 260.dp).fillMaxWidth()) {
                scope.launch {
                    if (state.environment.reducedMotion) pager.scrollToPage(it) else pager.animateScrollToPage(it)
                }
            }
        }
        Tool(R.drawable.dls_more, "音轨操作", enabled = track != null) {
            if (track != null) {
                if (external) go(Page.Track)
                else menu(track.title, buildList {
                    add(SheetAction("本曲字幕", R.drawable.dls_book) { go(Page.Track) })
                    if (tab != PlayerTab.Cover) add(library.favoriteAction(track))
                    add(SheetAction("加入歌单", R.drawable.ic_playlist_plus) { library.addToPlaylist(track) })
                    edition(track)?.let { plan ->
                        add(SheetAction("查看作品", R.drawable.dls_library) { go(Page.Work, plan.entry.work.key) })
                    }
                })
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = maxWidth >= 590.dp && maxHeight < 470.dp
        val pages: @Composable (Modifier) -> Unit = { modifier ->
            HorizontalPager(pager, modifier) { index ->
                when (tabs[index]) {
                    PlayerTab.Lyrics -> LyricsPage()
                    PlayerTab.Cover -> CoverPage(track)
                    PlayerTab.Info -> InfoPage(track)
                }
            }
        }
        if (split) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                pages(Modifier.weight(1f).fillMaxHeight())
                Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) { PlaybackControls() }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                pages(Modifier.weight(1f).fillMaxWidth())
                PlaybackControls()
            }
        }
    }
}

@Composable private fun NativePlayerScreen.CoverPage(track: AudioTrack?) {
    val plan = track?.let(::edition)
    val name = plan?.entry?.work?.name ?: track?.title ?: "还没有播放音轨"
    val detail = if (plan != null) listOf(plan.track.title, plan.edition, plan.entry.credits)
        .filter(String::isNotBlank).joinToString(" · ") else track?.let(::subtitle).orEmpty()
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 26.dp), contentAlignment = Alignment.Center) {
        val compact = maxHeight < 300.dp
        val coverWidth = minOf(maxWidth, 450.dp, (maxHeight - if (compact) 78.dp else 122.dp)
            .coerceAtLeast(60.dp) * if (plan == null) 1f else 1.22f)
        val pixels = with(LocalDensity.current) { coverWidth.roundToPx().coerceIn(1, 1440) }
        Column(Modifier.widthIn(max = 450.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Cover(track, pixels, Modifier.width(coverWidth).aspectRatio(if (plan == null) 1f else 1.22f), radius = 22.dp)
            Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(name, if (compact) 19 else 23, bold = true, lines = if (compact) 1 else 2)
                    if (detail.isNotBlank()) Label(detail, 14, color = muted,
                        modifier = Modifier.padding(top = 5.dp), lines = 1)
                }
                if (!external && track != null) {
                    val liked = library.isFavorite(track)
                    Tool(if (liked) R.drawable.dls_heart_filled else R.drawable.dls_heart,
                        library.favoriteTitle(track), color = if (liked) green else muted) { host.favorite(track.id) }
                }
            }
        }
    }
}

@Composable private fun NativePlayerScreen.InfoPage(track: AudioTrack?) {
    if (track == null) {
        Block("还没有播放音轨")
        return
    }
    val plan = edition(track)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(track, 240, Modifier.size(74.dp), radius = 15.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Label(track.title, 20, bold = true)
                Label(subtitle(track), 14, color = muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (track.comment.isNotBlank()) Label(track.comment, 15, modifier = Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(18.dp))
        val fields = listOf(
            "声优" to plan?.entry?.work?.actor, "社团" to plan?.entry?.work?.circle, "编号" to plan?.entry?.number,
            "专辑" to track.album.takeUnless { it == "未知专辑" }, "时长" to clock(transport.duration),
            "文件" to track.fileName, "字幕" to learning.subtitleName.ifEmpty { host.getString(learning.subtitleStatus) }
        )
        fields.forEach { (title, value) ->
            if (!value.isNullOrBlank()) Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                Label(title, 14, color = muted, modifier = Modifier.width(64.dp))
                Label(value, 14, modifier = Modifier.weight(1f))
            }
        }
        if (plan != null && !external) {
            Spacer(Modifier.height(14.dp))
            Control("查看作品", Modifier.fillMaxWidth(), icon = R.drawable.dls_library) { go(Page.Work, plan.entry.work.key) }
        }
    }
}

@Composable private fun NativePlayerScreen.PlaybackControls() {
    val track = current
    val playing = transport.playing
    val setting = state.sleep
    val timer = when (setting.mode) {
        SleepMode.Timer -> "${setting.minutes} 分钟"
        SleepMode.End -> "本首结束"
        SleepMode.Off -> "定时"
    }
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(horizontal = 9.dp)) { SeekTime("播放进度", false) }
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp),
            horizontalArrangement = if (external) Arrangement.Center else Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            if (!external) Tool(if (prefs.shuffle) R.drawable.dls_shuffle else R.drawable.dls_repeat, settings.orderName(),
                color = if (prefs.shuffle || prefs.repeat == PlaybackRepeat.One) green else muted) { settings.order() }
            if (!external || folderPlayer) Tool(R.drawable.dls_previous, "上一首",
                enabled = track != null && (!folderPlayer || host.canSkip(-1))) { host.skipTrack(true) }
            if (folderPlayer) Spacer(Modifier.width(24.dp))
            Box(Modifier.size(64.dp).clip(CircleShape).background(green)
                .semantics { contentDescription = if (playing) "暂停" else "播放" }
                .clickable(enabled = track != null, role = Role.Button) { host.togglePlayback() },
                contentAlignment = Alignment.Center) {
                Glyph(if (playing) R.drawable.dls_pause else R.drawable.dls_play_solid, 29, onAccent)
            }
            if (folderPlayer) Spacer(Modifier.width(24.dp))
            if (!external || folderPlayer) Tool(R.drawable.dls_next, "下一首",
                enabled = track != null && (!folderPlayer || host.canSkip(1))) { host.skipTrack(false) }
            if (!external) Tool(R.drawable.dls_queue, "打开播放队列", color = muted) { go(Page.Queue) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Action(settings.speedLabel(), "调整播放速度", 1f, checked = prefs.speed != 1f) { settings.speed() }
            Action(if (state.range != null) "复听中 · 管理" else "复听与书签", "复听与书签",
                1.65f, R.drawable.dls_book, state.range != null, track != null) { go(Page.Practice) }
            if (!external) Action(timer, "睡眠定时", 1f, R.drawable.dls_clock, setting.mode != SleepMode.Off) { settings.sleep() }
        }
    }
}

@Composable private fun RowScope.Action(
    label: String, description: String, weight: Float, icon: Int? = null,
    checked: Boolean = false, enabled: Boolean = true, onClick: () -> Unit
) {
    val tint = if (checked) green else muted
    BoxWithConstraints(Modifier.weight(weight).clip(RoundedCornerShape(14.dp))
        .semantics { contentDescription = description }
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        val width = maxWidth.value
        val scale = LocalDensity.current.fontScale
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null && width > (label.length * 13 * scale + 25)) {
                Glyph(icon, 17, tint)
                Spacer(Modifier.width(6.dp))
            }
            Label(label, 13, color = tint, bold = checked, lines = 1)
        }
    }
}

@Composable internal fun NativePlayerScreen.SeekTime(title:String,practice:Boolean){
    val ms by host.uiModel.position.collectAsState()
    val duration=transport.duration
    var preview by remember(current?.id){mutableStateOf<Long?>(null)}
    val shown=preview ?: ms
    if(practice) Label("播放位置 · "+clock(shown),13, color = muted)
    val fraction = (shown.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f,1f)
    Box(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = title
        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        setProgress { target ->
            host.seekTo((duration * target.coerceIn(0f,1f).toDouble()).toLong())
            true
        }
    }) {
        Slider(
            value = fraction,
            onValueChange = { preview = (duration * it.toDouble()).toLong() },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            enabled = duration > 0,
            onValueChangeFinished = { preview?.let(host::seekTo); preview=null },
            thumb = { Spacer(Modifier.size(14.dp).background(green,RoundedCornerShape(50))) },
            track = { slider ->
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(line)) {
                    Spacer(Modifier.fillMaxHeight().fillMaxWidth(slider.value.coerceIn(0f,1f)).background(green))
                }
            }
        )
    }
    if (!practice) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Label(clock(shown), 12, color = muted)
        Label(clock(duration), 12, color = muted)
    }
}

@Composable private fun NativePlayerScreen.LyricTools(enabled: Boolean) {
    val choices = listOf(SubtitleMode.JAPANESE, SubtitleMode.CHINESE, SubtitleMode.BILINGUAL)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Segments(listOf("日", "中", "双"), choices.indexOf(prefs.language),
            Modifier.weight(1f).widthIn(max = 204.dp)) { host.language(choices[it]) }
        if (enabled) {
            Tool(R.drawable.dls_search, "查找台词") { current?.id?.let { go(Page.LyricSearch, it) } }
        }
        Tool(R.drawable.dls_sliders, "字幕显示") { go(Page.Display) }
    }
}

@Composable private fun NativePlayerScreen.LyricsPage() {
    val model=learning
    val hasLines=remember(model.rendered){model.rendered.any {it.cue.kind==CueKind.DIALOGUE}}
    Column(Modifier.fillMaxSize()){
        val owner = current?.id
        LyricTools(hasLines && owner != null && host.ownsSubtitle(owner))
        if(hasLines && !model.audioFailed && !state.audioFailed){
            val scenes=remember(model.rendered){model.rendered.filter { it.cue.kind==CueKind.SCENE }}
            if(scenes.isNotEmpty()) Scene(scenes)
            val style=LyricStyle(prefs.language.languageCode,prefs.ruby,prefs.font,prefs.rubyScale,prefs.depth,state.environment.reducedMotion,
                ink.toArgb(), muted.toArgb(), green.toArgb(), panel.toArgb(), paper.toArgb())
            val offset=state.subtitles
            val duration=transport.duration
            val time=host.uiModel.position.collectAsState()
            val doc=model.document
            val latestSeek by rememberUpdatedState<(RenderedCue)->Unit>({r->host.seekTo((r.cue.startMs+offset.offset).coerceIn(0,duration.coerceAtLeast(0)))})
            val latestCorrect by rememberUpdatedState<(RenderedCue)->Unit>({r->host.correctReading(offset.key,r.cue.id)})
            key(current?.id,doc?.fingerprint) {
                AndroidView(
                    factory = { context -> NativeLyrics(context,style,{latestSeek(it)},{latestCorrect(it)}) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    update = { view ->
                        view.content(model.rendered,style,doc?.id=="parallel")
                        view.time(time.value,offset.offset,duration)
                    }
                )
            }
        } else {
            val msg=LyricPlaceholder.forState(model,state.audioFailed)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                Label(msg.title,18,bold=true);if(msg.detail.isNotBlank()) Block(msg.detail)
                when(msg.action){
                    LyricRecovery.DIRECTORY->Control("授权当前音乐文件夹",primary=true,run=host::requestSubtitleDirectory)
                    LyricRecovery.SUBTITLE->Control(if(model.subtitleStatus==R.string.himitsu_subtitle_missing) "选择字幕" else "重新选择字幕",primary=true,run=host::selectSubtitle)
                    LyricRecovery.AUDIO->Control("重新选择音频",primary=true){if(folderPlayer){if(!back()) host.finish()} else if(external) host.chooseIncomingAudio() else select(Section.Folders)}
                    null->Unit
                }
            }
        }
        if(hasLines && model.readingBusy) Block("读音生成中")
        if(hasLines && model.readingFailed) Control("自动读音失败，点此重试"){host.ruby(true)}
    }
}
@Composable private fun NativePlayerScreen.Scene(scenes:List<RenderedCue>){
    val ms by host.uiModel.position.collectAsState()
    val text=scenes.filter { it.cue.activeAt(ms, transport.duration, state.subtitles.offset) }.joinToString(" · "){ row ->
        when(prefs.language){SubtitleMode.CHINESE->row.cue.chinese.orEmpty();SubtitleMode.BILINGUAL->listOfNotNull(row.cue.japaneseText,row.cue.chinese).filter(String::isNotEmpty).joinToString(" / ");else->row.cue.japaneseText}
    }
    if(text.isNotEmpty()) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Label(text,13, color = muted)}
}
