package com.github.anrimian.musicplayer.ui.v12

import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class NativeWorks(private val ui:NativePlayerScreen,saved:Bundle?) {
    private var grouping by mutableStateOf(saved?.getString("native.workGroup") ?: "作品")
    private var query by mutableStateOf(saved?.getString("native.workQuery").orEmpty())
    private var editing by mutableStateOf<Work?>(null)
    private var creating by mutableStateOf(false)
    private val groups=listOf("作品","声优","社团")
    fun save(out:Bundle){out.putString("native.workGroup",grouping);out.putString("native.workQuery",query)}
    @Composable fun Roots()=with(ui) {
        val roots = state.library.roots
        Header("音声根目录","返回上一页") {
            Tool(R.drawable.dls_refresh,"刷新扫描",enabled=!roots.scanning,run=host::refreshVoiceRoots)
            Tool(R.drawable.dls_add,"添加音声根目录",run=host::pickVoiceRoot)
        }
        Block(if (roots.scanning) "正在扫描授权目录…" else "所选目录及其子目录中的音频都会入库，包括含 .nomedia 的目录。")
        if(roots.entries.isEmpty()) Control("选择音声根目录",Modifier.padding(horizontal=16.dp),true,run=host::pickVoiceRoot)
        Rows(roots.entries.map {root->
            val path=runCatching { android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(root.uri)) }.getOrDefault(root.uri)
            NativeRow(root.name,root.error.ifEmpty {path},R.drawable.dls_folder,
                extraIcon=R.drawable.ic_delete_outline,extraLabel="移除 "+root.name,
                extra={confirm("移除音声根目录","移除「"+root.name+"」？原文件和收听记录会保留。"){host.removeVoiceRoot(root.uri)}})
        },"voice-roots")
    }

    @Composable fun Show(dest:Destination)=with(ui){
        val known=remember(catalog,state.study.works){
            val roots=catalog.directories.values.filter { VoiceWorks.rj.containsMatchIn(it.name) }.mapTo(linkedSetOf()){it.path}
            catalog.tracks.map {it.voiceWork}.filter(String::isNotBlank).forEach(roots::add)
            val saved=state.study.works.associateBy {it.key}
            (roots+saved.keys).associateWith {VoiceWorks.work(it,saved[it])}
        }
        editing?.let {work->Editor(work)}
        if(dest.page==Page.Work){Detail(known,dest.key);return@with}
        Header("作品库",if(dest.page==Page.Library) null else "返回文件夹"){
            Tool(R.drawable.dls_folder,"管理音声根目录"){go(Page.VoiceRoots)}
            Tool(R.drawable.dls_add,"指定作品根目录"){
                val dirs=catalog.directories.values.filter {it.path.isNotEmpty()}.sortedWith(compareBy(naturalOrder){it.path})
                if(dirs.isEmpty()) host.error("请先添加音声根目录或允许访问音乐库") else choose("指定作品根目录",dirs.map {it.path},-1){i->
                    val dir=dirs[i];creating=true;editing=known[dir.path] ?: VoiceWorks.work(dir.path)
                }
            }
        }
        Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)){
            Field(query,{query=it},"作品名、RJ 编号、声优或社团","搜索作品",Modifier.fillMaxWidth())
            Choice("分组方式",grouping){choose("分组方式",groups,groups.indexOf(grouping)){grouping=groups[it]}}
        }
        // A grid anchored on a restored manual work would skip newly loaded titles on cold start.
        if(state.library.loading) { Block("正在读取作品库…");return@with }
        val grouped=remember(known,query,grouping){
            sortedMapOf<String,MutableList<Work>>(naturalOrder).apply {
                known.values.sortedWith(compareBy(naturalOrder){it.name}).forEach {w->
                    if(listOf(w.name,w.key,w.actor,w.circle).any {it.contains(query.trim(),true)}){
                        val labels=when(grouping){"声优"->w.actor.split(Regex("[,，、;；]")).map(String::trim).filter(String::isNotBlank).distinct()
                            "社团"->listOf(w.circle);else->listOf("")}
                        labels.ifEmpty {listOf("")}.forEach {getOrPut(it){mutableListOf()}.add(w)}
                    }
                }
            }
        }
        if(grouped.isEmpty()) {
            Block(when { query.isNotBlank()->"没有匹配的作品";state.library.roots.scanning->"正在扫描音声目录…";else->"还没有作品。选择存放音声的目录即可开始。" })
            if(query.isBlank()) Control("管理音声根目录",Modifier.padding(horizontal=16.dp),true){go(Page.VoiceRoots)}
        }
        LazyVerticalGrid(columns=GridCells.Fixed(2),contentPadding=PaddingValues(start=14.dp,end=14.dp,bottom=16.dp),
            horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            grouped.forEach { (group,works)->
                if(grouping!="作品") item(span={GridItemSpan(2)}){Label(group.ifEmpty {"未填写"+grouping}+" · "+works.size+" 部",15,bold=true)}
                items(works,key={w->group.length.toString()+":"+group+w.key}){w->
                    val track=remember(catalog,known,w.key){firstWorkTrack(catalog.directories[w.key],known.keys)}
                    Column(Modifier.fillMaxWidth().clickable {go(Page.Work,w.key)},verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        WorkCover(track,w.key,Modifier.fillMaxWidth().aspectRatio(4f/3f))
                        Label(w.name,15,bold=true,lines=2)
                        Label(w.actor.ifBlank {w.circle.ifBlank {VoiceWorks.rj.find(w.key.substringAfterLast('/'))?.value ?: w.key.substringAfterLast('/')}},12,muted,lines=1)
                    }
                }
            }
        }
    }

    @Composable private fun WorkCover(track: NativeAudio?, root: String, modifier: Modifier) = with(ui) {
        BoxWithConstraints(modifier) {
            val size=with(androidx.compose.ui.platform.LocalDensity.current){maxWidth.roundToPx().coerceAtLeast(1)}
            Cover(track,size,Modifier.fillMaxSize(),root)
        }
    }
    @Composable private fun Detail(all:Map<String,Work>,key:String)=with(ui){
        val w=all[key] ?: run {Header("作品","返回作品列表");Block("作品已移除");return@with}
        Header(w.name,"返回作品列表"){Tool(R.drawable.dls_edit,"编辑作品信息"){creating=false;editing=w}}
        val versions=remember(catalog,all,key){workVersions(catalog.directories[key],all.keys)}
        val version=w.version.takeIf {it in versions} ?: versions.keys.firstOrNull()
        val tracks=versions[version].orEmpty()
        if(tracks.isEmpty()){
            Block("作品目录里没有可读取的音轨。请检查存储设备并刷新曲库。");Control("重新关联作品目录"){relink(w)};return@with
        }
        val ids=remember(tracks){tracks.map {it.id.toLong()}}
        var saved by remember(ids){mutableStateOf<WorkPosition?>(null)}
        suspend fun position():WorkPosition?=try {host.workPosition(ids)} catch(e:CancellationException){throw e} catch(e:Exception){host.error("续听进度读取失败");null}
        LaunchedEffect(ids,current?.id,transport.playing){saved=position()}
        val scope=rememberCoroutineScope()
        LazyColumn(Modifier.fillMaxWidth(),contentPadding=PaddingValues(bottom=16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                        WorkCover(tracks.first(),key,Modifier.widthIn(max=320.dp).fillMaxWidth().aspectRatio(4f/3f))
                    }
                    Label(w.name,20,bold=true)
                    val credits=listOfNotNull(w.actor.takeIf(String::isNotBlank)?.let {"声优 · "+it},
                        w.circle.takeIf(String::isNotBlank)?.let {"社团 · "+it})
                    credits.forEach {Label(it,14,muted)}
                }
            }
            item { Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Choice("偏好版本",version.orEmpty().ifEmpty{"根目录音轨"}){
                val names=versions.keys.toList();choose("偏好版本",names.map {it.ifEmpty {"根目录音轨"}},names.indexOf(version)){host.saveWork(w.copy(version=names[it]))}
            }
            val previous=saved
            val track=tracks.find {it.id==previous?.id}
            if(previous!=null && track!=null) Control("继续收听 · "+track.fileName.ifEmpty {track.title}+" · "+clock(previous.ms.takeIf {it<track.duration} ?: 0),
                Modifier.fillMaxWidth(),true){
                scope.launch {
                    val latest=position() ?: previous
                    val index=tracks.indexOfFirst {it.id==latest.id}
                    if(index>=0) play(tracks,index,latest.ms.takeIf {it<tracks[index].duration} ?: 0)
                }
            }
            Control("从第一轨开始 · ${tracks.size} 首",Modifier.fillMaxWidth(),track==null){play(tracks,0,0)}
        }
            }
            itemsIndexed(tracks,key={_,t->t.id}) { i,t->
                Box(Modifier.padding(horizontal=16.dp)){ListRow(NativeRow(t.title,number=i+1){play(tracks,i)})}
            }
        }
    }
    @Composable private fun Editor(w:Work)=with(ui){
        var name by rememberSaveable(w.key){mutableStateOf(w.name)}
        var actor by rememberSaveable(w.key){mutableStateOf(w.actor)}
        var circle by rememberSaveable(w.key){mutableStateOf(w.circle)}
        AlertDialog(onDismissRequest={editing=null},title={Label(if(creating) "指定作品根目录" else "编辑作品信息",17,bold=true)},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Label(w.key,13,muted);Field(name,{name=it},"作品名");Field(actor,{actor=it},"声优");Field(circle,{circle=it},"社团")
                if(!creating && state.study.works.any {it.key==w.key}) TextButton(onClick={relink(w)}){Label("重新关联作品目录")}
            }
        },confirmButton={TextButton(enabled=name.isNotBlank(),onClick={
            if(host.saveWork(w.copy(name=name.trim(),actor=actor.trim(),circle=circle.trim()))){editing=null;if(creating) go(Page.Work,w.key)}
        }){Label("保存作品")}},dismissButton={TextButton(onClick={editing=null}){Label("取消")}})
    }
    private fun relink(w:Work)=with(ui){
        val dirs=catalog.directories.values.filter {it.path.isNotEmpty() && it.path!=w.key && !it.path.startsWith(w.key+"/")}.sortedWith(compareBy(naturalOrder){it.path})
        if(dirs.isEmpty()){host.error("没有可关联的目录");return@with}
        choose("重新关联作品目录",dirs.map {it.path},-1){i->
            val dest=dirs[i].path
            confirm("确认关联","将「${w.name}」关联到 $dest？"){host.moveWork(w.key,dest){editing=null;back();go(Page.Work,dest)}}
        }
    }
}

internal fun workVersions(dir:NativeDirectory?,roots:Set<String>, order:Comparator<NativeAudio> = NativeCatalog.trackOrder):Map<String,List<NativeAudio>> {
    if(dir==null) return emptyMap()
    val result=linkedMapOf<String,List<NativeAudio>>()
    if(dir.tracks.isNotEmpty()) result[""]=dir.tracks.sortedWith(order)
    fun collect(node:NativeDirectory,out:MutableList<NativeAudio>){
        if(node.path in roots) return
        out+=node.tracks;node.children.values.forEach {collect(it,out)}
    }
    dir.children.values.forEach {child->
        val tracks=mutableListOf<NativeAudio>();collect(child,tracks)
        if(tracks.isNotEmpty()) result[child.name]=tracks.sortedWith(order)
    }
    return result
}
private fun firstWorkTrack(dir: NativeDirectory?, roots: Set<String>): NativeAudio? {
    if (dir == null) return null
    return dir.tracks.firstOrNull() ?: dir.children.values.firstNotNullOfOrNull {
        if(it.path in roots) null else firstWorkTrack(it,roots)
    }
}
