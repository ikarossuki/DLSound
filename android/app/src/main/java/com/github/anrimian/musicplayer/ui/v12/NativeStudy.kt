package com.github.anrimian.musicplayer.ui.v12

import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.ui.learning.CueKind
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
            val originals=catalog.tracks.sortedWith(compareBy(naturalOrder,::trackSource))
            choose("重新关联音轨",originals.map(::trackSource),-1){i->
                val next=trackSource(originals[i])
                confirm("保存关联",mark.source+"\n→ "+next){if(host.saveMark(mark.copy(source=next))) host.error("书签已关联")}
            }
        } else host.practice(track.id,mark.start,mark.end,open=true,pauseAtEnd=true){if(route.page==Page.Marks) openPlayer(PlayerTab.Lyrics)}
    }
    private fun remove(mark:Bookmark)=ui.confirm("删除书签","删除「${mark.name}」？"){ui.host.deleteMark(mark.key)}
    @Composable fun Show(page:Page)=with(ui){
        val marks=state.study.bookmarks
        if(page==Page.Marks){
            Header("我的书签","返回上一页")
            if(marks.isEmpty()) Block("还没有书签。播放时打开「复听与书签」即可保存。")
            Rows(marks.map {m->NativeRow(m.name,m.title+" · "+clock(m.start)+(m.end?.let{" – "+clock(it)} ?: ""),R.drawable.dls_book,
                extraIcon=R.drawable.ic_delete_outline,extraLabel="删除书签 "+m.name,extra={remove(m)}){open(m)} },"marks")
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
        Column(Modifier.fillMaxWidth().heightIn(max=(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp*.69f).dp)
            .verticalScroll(rememberScrollState()).padding(horizontal=2.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Choice("播放遍数",if(passes==0) "无限循环" else "$passes 遍"){
                val choices=listOf(1,3,5,0);choose("播放遍数",listOf("1 遍","3 遍","5 遍","无限循环"),choices.indexOf(passes)){passes=choices[it]}
            }
            PracticeLine(track)
            val range=state.range
            if(range!=null) Label(when {range.sentence>0->"逐句复听 · 第 ${range.sentence} / ${range.sentenceCount} 句";range.passes>0->"剩 ${range.passes} 遍";else->"无限循环"},13,muted)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Control("设 A 点"+if(start>=0) " · "+clock(start) else ""){start=at();end=-1}
                val position by host.uiModel.position.collectAsState()
                Control("设 B 点"+if(end>=0) " · "+clock(end) else "",enabled=start>=0 && position>start){end=at()}
            }
            SeekTime("调整取点位置",true)
            Control("播放 A–B 区间",Modifier.fillMaxWidth(),enabled=valid){host.practice(track.id,start,end,passes)}
            if(range!=null) Control("结束复听",Modifier.fillMaxWidth()){host.practice(track.id)}
            Label("保存书签",16,bold=true,modifier=Modifier.padding(top=10.dp))
            Field(name,{name=it.take(100)},"书签名称（可选）","书签名称",Modifier.fillMaxWidth())
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Control("保存当前时间点"){mark(at())};Control("收藏 A–B 片段",enabled=valid){mark(start,end)}
            }
            Label("本曲书签",16,bold=true)
            val selected=marks.filter {it.source==target}
            if(selected.isEmpty()) Label("还没有书签。播放时打开「复听与书签」，即可保存时间点或片段。",13,muted)
            selected.forEach { m-> Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={open(m)},modifier=Modifier.weight(1f)){Label(m.name+" · "+clock(m.start))}
                Tool(R.drawable.ic_delete_outline,"删除书签 "+m.name){remove(m)}
            }}
        }
    }
    @Composable private fun PracticeLine(track:NativeAudio)=with(ui){
        val ms by host.uiModel.position.collectAsState()
        val duration=transport.duration
        val offset=state.subtitles.offset
        val cue=learning.rendered.firstOrNull { it.cue.kind==CueKind.DIALOGUE && it.cue.activeAt(ms-offset,duration)
            && (learning.document?.id!="parallel" || it.cue.japaneseText.isNotBlank()) }?.cue
        Control("复听当前句",Modifier.fillMaxWidth(),true,cue!=null){
            if(cue!=null) host.practice(track.id,(cue.startMs+offset).coerceIn(0,duration),
                ((cue.endMs ?: duration).coerceAtMost(duration)+offset).coerceIn(0,duration),passes)
        }
        Control("逐句连续复听",Modifier.fillMaxWidth()){
            if(passes==0) host.error("请为每句选择有限的播放遍数") else learning.document?.let{host.practice(track.id,passes=passes,fingerprint=it.fingerprint)} ?: host.error("请先加载字幕")
        }
        cue?.japaneseText?.takeIf(String::isNotBlank)?.let { Label(it,12,muted) }
    }
}
