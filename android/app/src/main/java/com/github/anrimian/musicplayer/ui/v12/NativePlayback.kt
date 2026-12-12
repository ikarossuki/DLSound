package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.ui.learning.CueKind
import com.github.anrimian.musicplayer.ui.learning.RenderedCue
import com.github.anrimian.musicplayer.ui.learning.SubtitleMode
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@Composable internal fun NativePlayerScreen.Player() {
    val track=current
    val tabs=PlayerTab.entries
    val pager=rememberPagerState(initialPage=tab.ordinal) { tabs.size }
    val scope=rememberCoroutineScope()
    LaunchedEffect(tab){ if(pager.currentPage!=tab.ordinal) pager.scrollToPage(tab.ordinal) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { tab = tabs[it] }
    }
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
        Tool(R.drawable.dls_down,if(folderPlayer) "返回音频文件夹" else if(external) "返回文件管理器" else "收起播放器，返回曲库"){if(!back()) host.finish()}
        Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Label(track?.title ?: "暂无播放",15,bold=true,lines=1)}
        Tool(R.drawable.dls_more,"音轨操作"){
            if(track!=null) { if(external) go(Page.Track) else menu(track.title,listOf("本曲字幕" to {go(Page.Track)},
                library.favoriteTitle(track) to {host.favorite(track.id)},"加入歌单" to {library.addToPlaylist(track)})) }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.weight(1f).height(44.dp).semantics {contentDescription="调整播放速度"}.clickable { settings.speed() },contentAlignment=Alignment.Center){Label(settings.speedLabel(),13,muted,lines=1)}
            if(!external) Tool(R.drawable.dls_clock,"睡眠定时",Modifier.weight(1f)){settings.sleep()} else Spacer(Modifier.weight(1f))
        }
        tabs.forEach { target -> Box(Modifier.size(48.dp)
            .semantics { selected=target==tab }.clickable { scope.launch { pager.scrollToPage(target.ordinal) } },contentAlignment=Alignment.Center) {
            Text(target.title,fontSize=13.sp,color=if(target==tab) green else muted,
                textDecoration=if(target==tab) androidx.compose.ui.text.style.TextDecoration.Underline else null)
        } }
        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically){
            if(tab==PlayerTab.Lyrics) {
                Box(Modifier.weight(1f).height(44.dp).semantics {contentDescription="字幕语言："+settings.languageName()}.clickable {
                    val choices=listOf(SubtitleMode.JAPANESE,SubtitleMode.CHINESE,SubtitleMode.BILINGUAL);host.language(choices[(choices.indexOf(prefs.language)+1)%3])
                },contentAlignment=Alignment.Center){Label(when(prefs.language){SubtitleMode.CHINESE->"中";SubtitleMode.BILINGUAL->"双";else->"日"},12,green,modifier=Modifier.background(green.copy(alpha=.08f),RoundedCornerShape(7.dp)).padding(6.dp))}
                Tool(R.drawable.dls_sliders,"字幕显示",Modifier.weight(1f)){go(Page.Display)}
            }
        }
    }
    Column(Modifier.fillMaxSize()){
        HorizontalPager(pager,Modifier.weight(1f).fillMaxWidth()) { i->
            when(tabs[i]){
                PlayerTab.Lyrics->LyricsPage()
                PlayerTab.Cover->Column(Modifier.fillMaxSize().padding(horizontal=24.dp,vertical=10.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                    val cfg=LocalConfiguration.current
                    Cover(track,850,Modifier.size(minOf(300,cfg.screenWidthDp-60,(cfg.screenHeightDp*.38f).toInt()).coerceAtLeast(60).dp))
                    Label(track?.title ?: "还没有播放音轨",20,bold=true,modifier=Modifier.padding(top=24.dp,bottom=6.dp),lines=2)
                    Label(track?.artist.orEmpty(),13,muted)
                }
                PlayerTab.Info->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){Cover(track,192,Modifier.size(64.dp));Column(Modifier.padding(start=14.dp)){
                        Label(track?.title ?: "暂无音轨",17,bold=true);Label(track?.artist.orEmpty(),12,muted)
                    }}
                    Label(track?.comment.orEmpty().ifEmpty{"本地音频"},14,modifier=Modifier.padding(vertical=20.dp))
                    for((name,value) in listOf("专辑" to track?.album,"时长" to clock(transport.duration),"来源" to track?.fileName,
                        "字幕" to learning.subtitleName.ifEmpty {host.getString(learning.subtitleStatus)})){
                        Row(Modifier.heightIn(min=42.dp),verticalAlignment=Alignment.CenterVertically){Label(name,12,muted,modifier=Modifier.width(56.dp));Label(value.orEmpty().ifEmpty{"—"},12)}
                        HorizontalDivider(color=line)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal=22.dp)){
            SeekTime("播放进度",false)
            Row(Modifier.fillMaxWidth().heightIn(min=74.dp),horizontalArrangement=if(external) Arrangement.Center else Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                if(!external) Tool(if(prefs.shuffle) R.drawable.dls_shuffle else R.drawable.dls_repeat,settings.orderName()){settings.order()}
                if(!external || folderPlayer) Tool(R.drawable.dls_previous,"上一首",enabled=track!=null && (!folderPlayer || host.canSkip(-1))){host.skipTrack(true)}
                if(external && folderPlayer) Spacer(Modifier.width(30.dp))
                val playing=transport.playing
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(50)).background(green)
                    .semantics {contentDescription=if(playing) "暂停" else "播放"}.clickable(enabled=track!=null){host.togglePlayback()},contentAlignment=Alignment.Center){
                    Glyph(if(playing) R.drawable.dls_pause else R.drawable.dls_play_solid,26,Color.White)
                }
                if(external && folderPlayer) Spacer(Modifier.width(30.dp))
                if(!external || folderPlayer) Tool(R.drawable.dls_next,"下一首",enabled=track!=null && (!folderPlayer || host.canSkip(1))){host.skipTrack(false)}
                if(!external) Tool(R.drawable.dls_queue,"打开播放队列"){go(Page.Queue)}
            }
        }
    }
}

@Composable internal fun NativePlayerScreen.SeekTime(title:String,practice:Boolean){
    val ms by host.uiModel.position.collectAsState()
    val duration=transport.duration
    var preview by remember(current?.id){mutableStateOf<Long?>(null)}
    val shown=preview ?: ms
    if(practice) Label("播放位置 · "+clock(shown),13,muted)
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
            modifier = Modifier.fillMaxWidth().height(if(practice) 36.dp else 48.dp),
            onValueChangeFinished = { preview?.let(host::seekTo); preview=null },
            thumb = { Spacer(Modifier.size(12.dp).background(green,RoundedCornerShape(50))) },
            track = { slider ->
                Box(Modifier.fillMaxWidth().height(3.dp).background(line)) {
                    Spacer(Modifier.fillMaxHeight().fillMaxWidth(slider.value.coerceIn(0f,1f)).background(green))
                }
            }
        )
    }
    if(!practice) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Label(clock(shown),11,muted)
        Box(Modifier.weight(1f).clickable(enabled=current!=null){go(Page.Practice)}.heightIn(min=28.dp),contentAlignment=Alignment.Center){
            Label(if(state.range!=null) "复听中 · 管理" else "复听与书签",13,bold=true)
        }
        Label(clock(duration),11,muted)
    }
}

@Composable private fun NativePlayerScreen.LyricsPage() {
    val model=learning
    val hasLines=remember(model.rendered){model.rendered.any {it.cue.kind==CueKind.DIALOGUE}}
    Column(Modifier.fillMaxSize()){
        if(hasLines && !model.audioFailed && !state.audioFailed){
            val scenes=remember(model.rendered){model.rendered.filter { it.cue.kind==CueKind.SCENE }}
            if(scenes.isNotEmpty()) Scene(scenes)
            val dark=prefs.theme.dark(state.environment.systemDark)
            val style=LyricStyle(prefs.language.languageCode,prefs.ruby,prefs.font,prefs.rubyScale,prefs.depth,state.environment.reducedMotion,
                ink.toArgb(),(if(dark) Color(0xffc9cdd0) else Color(0xff3e464b)).toArgb(),green.toArgb(),
                (if(dark) Color(0xff282d2a) else Color(0xffeef4f0)).toArgb(),paper.toArgb())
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
    val text=scenes.filter { it.cue.activeAt(ms-state.subtitles.offset,transport.duration) }.joinToString(" · "){ row ->
        when(prefs.language){SubtitleMode.CHINESE->row.cue.chinese.orEmpty();SubtitleMode.BILINGUAL->listOfNotNull(row.cue.japaneseText,row.cue.chinese).filter(String::isNotEmpty).joinToString(" / ");else->row.cue.japaneseText}
    }
    if(text.isNotEmpty()) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Label(text,13,muted)}
}
