package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.github.anrimian.musicplayer.R

internal data class NativeRow(
    val title: String, val detail: String = "", val icon: Int = 0, val meta: String = "",
    val extraIcon: Int = 0, val extraLabel: String = "", val active: Boolean = false,
    val extra: (() -> Unit)? = null, val trackId: String = "", val identity: String = "",
    val number: Int = 0, val chevron: Boolean = false, val profile: Boolean = false,
    val artwork: NativeAudio? = null, val titleLines: Int = 1, val open: () -> Unit = {}
)
internal val ink @Composable get() = MaterialTheme.colorScheme.onSurface
internal val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val green @Composable get() = MaterialTheme.colorScheme.primary
internal val paper @Composable get() = MaterialTheme.colorScheme.surface
internal val line @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val danger @Composable get() = MaterialTheme.colorScheme.error
private val primaryFill = Color(0xff00884e)

@Composable internal fun Label(text: String, size: Int = 15, color: Color = ink, bold: Boolean = false,
    modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color, fontSize = size.sp, lineHeight = (size * 1.23f).sp,
        letterSpacing = 0.sp, fontWeight = if(bold) FontWeight.Medium else FontWeight.Normal, maxLines = lines, overflow = TextOverflow.Ellipsis)
}
@Composable internal fun Glyph(id: Int, size: Int = 21, color: Color = ink) {
    Icon(painterResource(id), null, Modifier.size(size.dp), tint = color)
}
@Composable internal fun Tool(id: Int, name: String, modifier: Modifier = Modifier, enabled: Boolean = true, run: () -> Unit) {
    Box(modifier.size(44.dp,46.dp).semantics { contentDescription=name }.clickable(enabled=enabled,onClick=run),
        contentAlignment=Alignment.Center) { Glyph(id,color=if(enabled) ink else muted.copy(alpha=.45f)) }
}
@Composable internal fun Block(text: String, size: Int = 14) = Label(text,size,muted,modifier=Modifier.padding(horizontal=16.dp,vertical=9.dp))
@Composable internal fun Control(title: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, run: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(modifier.alpha(if(enabled) 1f else .45f).clip(shape).background(if(primary) primaryFill else paper)
        .border(1.dp,if(primary) primaryFill else line,shape)
        .clickable(enabled=enabled,onClick=run).heightIn(min=44.dp).padding(horizontal=9.dp,vertical=5.dp), contentAlignment=Alignment.Center) {
        Label(title,14,if(primary) Color.White else ink,true)
    }
}
@Composable internal fun Choice(title: String,value: String,run: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(onClick=run).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Label(title,14,modifier=Modifier.weight(1f)); Label(value,14); Glyph(R.drawable.dls_down,17)
    }
}
@Composable internal fun Field(value: String, set: (String)->Unit, hint: String, description: String=hint, modifier: Modifier=Modifier, focus: Boolean=false) {
    val requester=remember { FocusRequester() }
    val keyboard=LocalSoftwareKeyboardController.current
    // A separate decorative hint keeps the editable node and its accessible name together.
    Box(modifier.border(1.dp,line,RoundedCornerShape(7.dp)).padding(horizontal=12.dp,vertical=6.dp),
        contentAlignment=Alignment.CenterStart) {
        if (value.isEmpty()) Label(hint,15,muted,modifier=Modifier.clearAndSetSemantics {},lines=1)
        BasicTextField(value,set,Modifier.fillMaxWidth().focusRequester(requester).semantics { contentDescription=description },
            singleLine=true,textStyle=TextStyle(color=ink,fontSize=15.sp))
    }
    if(focus) LaunchedEffect(Unit) { requester.requestFocus(); keyboard?.show() }
}
@Composable internal fun NativePlayerScreen.Cover(track: NativeAudio?, size: Int, modifier: Modifier, workRoot: String? = null) {
    val root=workRoot ?: track?.let { nearestWorkRoot(it,state.study.works) }.orEmpty()
    val cached=track?.let { cachedArtwork(it,size,root,workRoot!=null) }
    val cover by produceState<android.graphics.Bitmap?>(cached,track,size,root,state.library.artworkRevision) {
        if(track==null) { value=null; return@produceState }
        value=cached ?: artwork(track,size,root,workRoot!=null)
    }
    val bitmap=cover
    if(bitmap!=null) Image(bitmap.asImageBitmap(),null,modifier.clip(RoundedCornerShape(6.dp)),contentScale=ContentScale.Crop)
    else Image(painterResource(R.drawable.dls_record_cover),null,modifier.clip(RoundedCornerShape(6.dp)),contentScale=ContentScale.Crop)
}
@Composable internal fun NativePlayerScreen.ListRow(item: NativeRow) {
    val queue=item.identity.isNotEmpty()
    val tile=item.artwork!=null || item.icon==R.drawable.dls_record_cover || item.icon==R.drawable.dls_heart
    val height=when {queue->58;tile->66;item.profile && item.detail.isNotEmpty()->59;item.profile->50;item.trackId.isNotEmpty()->54;else->48}
    Row(Modifier.fillMaxWidth().heightIn(min=height.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min=height.dp)
            .semantics { contentDescription=listOf(item.title,item.detail,item.meta).filter(String::isNotEmpty).joinToString("，") }
            .clickable(onClick=item.open)
            .padding(vertical=if(item.profile) 8.dp else 5.dp),verticalAlignment=Alignment.CenterVertically) {
            if(item.artwork!=null || item.icon==R.drawable.dls_record_cover) { Cover(item.artwork,128,Modifier.size(44.dp));Spacer(Modifier.width(13.dp)) }
            else if(item.icon!=0) {
                Glyph(item.icon,if(tile) 32 else 21,if(item.active || item.icon==R.drawable.dls_heart) green else muted)
                Spacer(Modifier.width(when { queue -> 9.dp; item.profile -> 14.dp; else -> 13.dp }))
            }
            else if(item.number>0) { Label(if(queue) item.number.toString().padStart(2,'0') else item.number.toString(),13,muted,modifier=Modifier.width(34.dp)) }
            Column(Modifier.weight(1f)) {
                Label(item.title,if(queue) 13 else 15,if(item.active) green else ink,true,lines=item.titleLines)
                if(item.detail.isNotEmpty()) Label(item.detail,if(queue) 11 else 12,muted,modifier=Modifier.padding(top=2.dp),lines=if(item.profile) 3 else 1)
            }
            Spacer(Modifier.width(5.dp))
            if(item.meta.isNotEmpty()) Label(item.meta,12,muted)
            if(item.chevron || item.profile) {
                Spacer(Modifier.width(14.dp))
                Glyph(R.drawable.dls_right,14,muted)
            }
        }
        item.extra?.let { run -> if(item.extraIcon==R.drawable.dls_sort) TextButton(onClick=run){Label("排序",14)}
            Tool(item.extraIcon,item.extraLabel,modifier=Modifier.width(if(item.extraIcon==R.drawable.dls_sort) 32.dp else 44.dp),run=run) }
    }
    if(!item.profile) HorizontalDivider(color=line,thickness=Dp.Hairline)
}
@Composable internal fun NativePlayerScreen.Rows(rows: List<NativeRow>, id: String, modifier: Modifier=Modifier) {
    scrollHolder.SaveableStateProvider(id) {
        val scrolling=rememberLazyListState()
        LazyColumn(modifier.fillMaxWidth(),state=scrolling,contentPadding=PaddingValues(horizontal=if(sheet) 2.dp else 16.dp)) {
            items(rows.size) { ListRow(rows[it]) }
        }
    }
}
@Composable internal fun Sheet(close: ()->Unit, content: @Composable ColumnScope.()->Unit) {
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        val dialogWindow = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(.5f) }
        BoxWithConstraints(Modifier.fillMaxSize().clickable(interactionSource=null,indication=null,onClick=close),contentAlignment=Alignment.BottomCenter) {
            Column(Modifier.widthIn(max=520.dp).fillMaxWidth().heightIn(max=maxHeight*.86f)
                .clip(RoundedCornerShape(topStart=16.dp,topEnd=16.dp)).background(paper)
                .clickable(interactionSource=null,indication=null){}.imePadding().padding(start=18.dp,end=18.dp,top=16.dp,bottom=40.dp),content=content)
        }
    }
}
@Composable internal fun NativePlayerScreen.Header(title:String, back:String?=null, isSheet:Boolean=sheet, description:String?=null, tools:@Composable RowScope.()->Unit={}) {
    Row(Modifier.fillMaxWidth().heightIn(min=if(isSheet) 44.dp else 48.dp).padding(horizontal=if(isSheet) 0.dp else 8.dp),verticalAlignment=Alignment.CenterVertically) {
        if(back!=null && !isSheet) Tool(R.drawable.dls_back,back) { if(!back()) host.finish() }
        Label(title,if(back==null) 19 else 17,bold=true,modifier=Modifier.weight(1f).then(if(description==null) Modifier else Modifier.semantics{contentDescription=description}).padding(start=if(back==null) 8.dp else 0.dp),lines=1)
        tools()
        if(isSheet) Tool(R.drawable.dls_close,back ?: "关闭面板"){back()}
    }
}
