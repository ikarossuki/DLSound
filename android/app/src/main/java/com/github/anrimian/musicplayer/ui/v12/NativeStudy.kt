package com.github.anrimian.musicplayer.ui.v12

import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.Bookmark
import com.github.anrimian.musicplayer.core.library.trackSource
import com.github.anrimian.musicplayer.core.subtitles.CueKind
import com.github.anrimian.musicplayer.core.subtitles.SubtitleMode
import java.util.UUID

internal class NativeStudy(private val ui:NativePlayerScreen,saved:Bundle?) {
    private var source by mutableStateOf(saved?.getString("native.boundSource").orEmpty())
    private var start by mutableLongStateOf(saved?.getLong("native.a",-1) ?: -1)
    private var end by mutableLongStateOf(saved?.getLong("native.b",-1) ?: -1)
    private var passes by mutableIntStateOf(saved?.getInt("native.passes",3) ?: 3)
    private var name by mutableStateOf(saved?.getString("native.markName").orEmpty())
    fun save(out:Bundle){
        out.putString("native.boundSource",source);out.putLong("native.a",start);out.putLong("native.b",end)
        out.putInt("native.passes",passes);out.putString("native.markName",name)
    }
    private fun open(mark:Bookmark)=with(ui){
        val track=current?.takeIf {trackSource(it)==mark.source} ?: catalog.tracks.find {trackSource(it)==mark.source}
        if(track==null){
            if(external || catalog.tracks.isEmpty()){host.error("请用原音频打开这个书签");return@with}
            val originals=catalog.tracks.sortedWith(compareBy(catalog.naturalOrder,::trackSource))
            choose("重新关联音轨",originals.map(::trackSource),-1){i->
                val next=trackSource(originals[i])
                confirm("保存关联",mark.source+"\n→ "+next){if(host.saveMark(mark.copy(source=next))) host.error("书签已关联")}
            }
        } else host.openBookmark(track.id, mark) {
            if (route.page == Page.Marks) openPlayer(PlayerTab.Lyrics)
        }
    }
    private fun remove(mark:Bookmark)=ui.confirm("删除书签","删除「${mark.name}」？","删除", destructive = true){ui.host.deleteMark(mark.key)}
    @Composable fun Show(page:Page)=with(ui){
        val marks=state.study.bookmarks
        if(page==Page.Marks){
            Header("我的书签","返回上一页")
            if(marks.isEmpty()) Block("还没有书签。播放时打开「复听与书签」即可保存。")
            Rows(marks.sortedByDescending { it.created }.map {m->NativeRow(m.name,m.title+" · "+clock(m.start)+(m.end?.let{" – "+clock(it)} ?: ""),R.drawable.dls_book,
                titleLines=2,extraIcon=R.drawable.ic_delete_outline,extraLabel="删除书签 "+m.name,extra={remove(m)}){open(m)} },"marks")
            return@with
        }
        Header("复听与书签","返回播放页")
        val track=current ?: run {Block("请先打开音轨");return@with}
        val target=trackSource(track)
        LaunchedEffect(target){if(source!=target){source=target;start=-1;end=-1;name=""}}
        val dur=transport.duration
        val valid=source==target && start>=0 && end>start && end<=dur
        fun at()=host.uiModel.position.value.coerceIn(0,dur.coerceAtLeast(0))
        fun mark(a:Long,b:Long?=null){
            if(a<0 || a>=dur || b!=null && b<=a){host.error("请先设置有效的时间位置");return}
            if(host.saveMark(Bookmark(UUID.randomUUID().toString(),target,track.title,name.trim().ifEmpty{track.title+" "+clock(a)},a,b,System.currentTimeMillis()))){
                name="";host.error("书签已保存")
            }
        }
        val selected = remember(marks, target) { marks.filter { it.source == target }.sortedByDescending { it.created } }
        var tab by rememberSaveable(target) { mutableIntStateOf(0) }
        Segments(listOf("复听", "书签 · ${selected.size}"), tab, Modifier.fillMaxWidth()) { tab = it }
        val range = state.range
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (range != null) {
                val status = when {
                    range.sentence > 0 -> "逐句复听 · 第 ${range.sentence} / ${range.sentenceCount} 句"
                    range.passes > 0 -> "剩 ${range.passes} 遍"
                    else -> "无限循环"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(status, 14, color = green, modifier = Modifier.weight(1f))
                    TextButton(onClick = { host.stopPractice(track.id) }) { Label("结束复听", 14, color = danger) }
                }
            }
            if (tab == 0) {
                Choice("播放遍数", if (passes == 0) "无限循环" else "$passes 遍") {
                    val choices = listOf(1, 3, 5, 0)
                    choose("播放遍数", listOf("1 遍", "3 遍", "5 遍", "无限循环"), choices.indexOf(passes)) {
                        passes = choices[it]
                    }
                }
                PracticeLine(track)
            }
            Column { SeekTime("调整取点位置", true) }
            if (tab == 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Control("设 A 点" + if (start >= 0) " · " + clock(start) else "", Modifier.weight(1f)) {
                        start = at()
                        end = -1
                    }
                    val position by host.uiModel.position.collectAsState()
                    Control("设 B 点" + if (end >= 0) " · " + clock(end) else "", Modifier.weight(1f),
                        enabled = start >= 0 && position > start) { end = at() }
                }
                Control("播放 A–B 区间", Modifier.fillMaxWidth(), primary = valid, enabled = valid) {
                    host.repeatClip(track.id, start, end, passes)
                }
                if (valid) Control("为片段添加书签", Modifier.fillMaxWidth()) { tab = 1 }
            } else {
                Field(name, { name = it.take(100) }, "书签名称（可选）", Modifier.fillMaxWidth(), "书签名称")
                Control("保存当前时间点", Modifier.fillMaxWidth(), true, icon = R.drawable.dls_book) { mark(at()) }
                if (valid) Control("收藏 A–B 片段 · " + clock(start) + " – " + clock(end), Modifier.fillMaxWidth()) {
                    mark(start, end)
                }
                Label("本曲书签", 16, bold = true, modifier = Modifier.padding(top = 10.dp))
                if (selected.isEmpty()) Label("保存时间点，或在复听页设置 A、B 两点后收藏片段。", 14, color = muted)
                selected.forEach { m ->
                    ListRow(NativeRow(m.name, clock(m.start) + (m.end?.let { " – " + clock(it) } ?: ""),
                        icon = R.drawable.dls_book, titleLines = 2, extraIcon = R.drawable.ic_delete_outline,
                        extraLabel = "删除书签 " + m.name, extra = { remove(m) }) { open(m) })
                }
            }
        }
    }
    @Composable private fun PracticeLine(track:AudioTrack)=with(ui){
        val ms by host.uiModel.position.collectAsState()
        val duration=transport.duration
        val offset=state.subtitles.offset
        val cue=learning.rendered.firstOrNull { it.cue.kind==CueKind.DIALOGUE && it.cue.activeAt(ms, duration, offset)
            && (learning.document?.id!="parallel" || it.cue.japaneseText.isNotBlank()) }?.cue
        val document = learning.document
        if (document == null || !host.ownsSubtitle(track.id)) {
            Label("载入字幕后可逐句复听，也可以直接设定 A–B 区间。", 14, color = muted)
            return@with
        }
        val display = when (prefs.language) {
            SubtitleMode.CHINESE -> cue?.chinese ?: cue?.japaneseText
            else -> cue?.japaneseText?.takeIf(String::isNotBlank) ?: cue?.chinese
        }
        if (!display.isNullOrBlank()) Label(display, 15, color = ink, lines = 3)
        val bounds = cue?.audioRange(duration, offset)
        Control("复听当前句", Modifier.fillMaxWidth(), true, bounds != null) {
            if (bounds != null) host.repeatClip(track.id, bounds.first, bounds.last, passes)
        }
        Control("逐句连续复听", Modifier.fillMaxWidth()) {
            host.repeatSentences(track.id, document.fingerprint, passes)
        }
    }
}
