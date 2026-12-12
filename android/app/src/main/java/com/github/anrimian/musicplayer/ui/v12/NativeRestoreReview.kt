package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*

@Composable internal fun NativePlayerScreen.RestorePage(dest:Destination) {
    val reviewing=dest.page==Page.RestoreReview
    Header(if(reviewing) "备份音轨匹配" else "选择本地音轨",if(reviewing) "返回文件与曲库" else "返回匹配结果")
    val matches=state.restore
    if(matches==null){
        if(!host.backups.hasRestoreDraft){Block("这份备份已处理完毕，可以返回文件与曲库。");return}
        Block("正在读取匹配记录…")
        LaunchedEffect(state.library.loading,state.library.error,state.environment.mediaPermission){host.backups.resumeRestore()}
        return
    }
    if(reviewing){
        val missing=matches.unresolved
        Block(if(missing.isEmpty()) "音轨已全部匹配，可以恢复备份。" else "已匹配 ${matches.tracks.size-missing.size} 首，还有 ${missing.size} 首待确认。涉及这些音轨的歌单会在补选后按原顺序恢复。")
        Column(Modifier.fillMaxSize()){
            Rows(matches.review.map { match->NativeRow(match.name,match.chosen?.path ?: match.path,
                meta=when{match.chosen!=null->"已选择";match.candidates.isEmpty()->"未找到";else->"多个匹配"},profile=true){go(Page.RestoreTrack,match.key)} },
                "restoreReview",Modifier.weight(1f))
            Control(if(missing.isEmpty()) "完成恢复" else "恢复已匹配项",Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),true,run=host.backups::finishRestore)
        }
        return
    }
    val match=matches.tracks.find {it.key==dest.key} ?: return
    val keyboard=LocalSoftwareKeyboardController.current
    var query by rememberSaveable(match.key){mutableStateOf("")}
    BoxWithConstraints(Modifier.fillMaxSize()){
        val compact=maxHeight<300.dp
        Column {
            val source="备份中的音轨\n"+match.path.ifBlank {match.name}
            Label(if(compact) match.name else source,14,muted,modifier=Modifier.padding(horizontal=16.dp,vertical=6.dp).semantics {contentDescription=source})
            Field(query,{query=it},"搜索曲库中的文件名或目录",modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp))
            val works=remember(state.study.works){state.study.works.associate {it.key to it.name}}
            fun workName(t:LocalBackupTrack):String {
                var dir=t.folder
                while(dir.isNotEmpty()){works[dir]?.let{return it};dir=dir.substringBeforeLast('/',"")}
                return t.folder.substringAfterLast('/')
            }
            val rows=remember(query,match,matches,works){
                val sourceTracks=if(query.isNotBlank() || match.candidates.isEmpty()) matches.local else match.candidates
                sourceTracks.filter {query.isBlank() || it.path.contains(query.trim(),true) || workName(it).contains(query.trim(),true)}.map { t->
                    NativeRow(t.name+" · "+workName(t),t.path,meta=clock(t.duration),profile=true,active=match.chosen==t,titleLines=2){
                        keyboard?.hide();host.backups.chooseBackupTrack(match.key,t)
                    }
                }
            }
            Block(when{rows.isEmpty()->"没有找到本地音轨";query.isBlank() && match.candidates.isNotEmpty()->"可能匹配的音轨 · ${rows.size}";else->"本地曲库 · ${rows.size}"})
            val scroll=rememberLazyListState()
            LaunchedEffect(query){scroll.scrollToItem(0)}
            LazyColumn(state=scroll,contentPadding=PaddingValues(horizontal=16.dp)){items(rows.size){ListRow(rows[it])}}
        }
    }
}
