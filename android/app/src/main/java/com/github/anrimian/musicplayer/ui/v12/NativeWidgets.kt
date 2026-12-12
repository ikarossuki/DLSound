package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.nearestWorkRoot

@Composable
internal fun windowSizeDp(): DpSize {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { DpSize(size.width.toDp(), size.height.toDp()) }
}

internal data class NativeRow(
    val title: String, val detail: String = "", val icon: Int = 0, val meta: String = "",
    val extraIcon: Int = 0, val extraLabel: String = "", val active: Boolean = false,
    val extra: (() -> Unit)? = null, val trackId: String = "", val identity: String = "",
    val number: Int = 0, val chevron: Boolean = false, val profile: Boolean = false,
    val artwork: AudioTrack? = null, val titleLines: Int = 1, val checked: Boolean? = null,
    val detailLines: Int = if (profile) 3 else 1, val open: () -> Unit = {}
)
internal val ink @Composable get() = MaterialTheme.colorScheme.onSurface
internal val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val green @Composable get() = MaterialTheme.colorScheme.primary
internal val paper @Composable get() = MaterialTheme.colorScheme.surface
internal val line @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val danger @Composable get() = MaterialTheme.colorScheme.error

@Composable internal fun Label(
    text: String, size: Int, modifier: Modifier = Modifier,
    color: Color = ink, bold: Boolean = false, lines: Int = Int.MAX_VALUE
) {
    Text(text, modifier, color, fontSize = size.sp, lineHeight = (size * 1.35f).sp,
        letterSpacing = 0.sp, fontWeight = if(bold) FontWeight.SemiBold else FontWeight.Normal, maxLines = lines, overflow = TextOverflow.Ellipsis)
}
@Composable internal fun Glyph(id: Int, size: Int = 21, color: Color = ink) {
    Icon(painterResource(id), null, Modifier.size(size.dp), tint = color)
}
@Composable internal fun Tool(
    id: Int, name: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = ink, run: () -> Unit
) {
    Box(
        modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = name }
            .clickable(enabled = enabled, role = Role.Button, onClick = run),
        contentAlignment = Alignment.Center
    ) {
        Glyph(id, 22, if (enabled) color else muted.copy(alpha = .45f))
    }
}

@Composable internal fun Block(text: String, size: Int = 14) =
    Label(text, size, color = muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))

@Composable internal fun Control(
    title: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true,
    icon: Int? = null, run: () -> Unit
) {
    val tint = if (primary) onAccent else ink
    Row(
        modifier.alpha(if (enabled) 1f else .46f).clip(RoundedCornerShape(15.dp))
            .background(if (primary) green else panel)
            .clickable(enabled = enabled, role = Role.Button, onClick = run)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Glyph(icon, 19, tint)
            Spacer(Modifier.width(7.dp))
        }
        Text(title, color = tint, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            lineHeight = 19.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center)
    }
}

@Composable internal fun Choice(title: String, value: String, run: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClick = run).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Label(title, 15, modifier = Modifier.weight(1f))
        Label(value, 14, color = green, modifier = Modifier.widthIn(max = 150.dp), lines = 2)
        Spacer(Modifier.width(5.dp))
        Glyph(R.drawable.dls_down, 16, muted)
    }
}

@Composable internal fun Field(
    value: String, set: (String) -> Unit, hint: String, modifier: Modifier = Modifier,
    description: String = hint, focus: Boolean = false
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var active by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.heightIn(min = 48.dp).background(panel, shape)
            .border(1.dp, if (active) green else Color.Transparent, shape)
            .clickable(interactionSource = null, indication = null) {
                requester.requestFocus()
                keyboard?.show()
            }.padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) Label(hint, 15, color = muted, modifier = Modifier.clearAndSetSemantics {}, lines = 1)
        BasicTextField(value, set, Modifier.fillMaxWidth().focusRequester(requester)
            .onFocusChanged { active = it.hasFocus }.semantics { contentDescription = description },
            singleLine = true, textStyle = TextStyle(color = ink, fontSize = 15.sp),
            cursorBrush = SolidColor(green))
    }
    if (focus) LaunchedEffect(Unit) { requester.requestFocus(); keyboard?.show() }
}

@Composable internal fun SearchHeader(
    value: String, hint: String, description: String, set: (String) -> Unit, dismiss: () -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Tool(R.drawable.dls_back, "关闭搜索", run = dismiss)
        Field(value, set, hint, Modifier.weight(1f), description, focus = true)
        if (value.isNotEmpty()) Tool(R.drawable.dls_close, "清空搜索") { set("") }
        else Spacer(Modifier.width(16.dp))
    }
}

@Composable internal fun NativePlayerScreen.Cover(
    track: AudioTrack?, size: Int, modifier: Modifier, workRoot: String? = null, radius: Dp = 10.dp
) {
    val root = workRoot ?: track?.let { nearestWorkRoot(it, state.study.works) }.orEmpty()
    val shape = RoundedCornerShape(radius)
    // Never flash the preceding track while a new thumbnail is decoding.
    key(track, size, root, workRoot != null, state.library.artworkRevision) {
        val cached = track?.let { cachedArtwork(it, size, root, workRoot != null) }
        val cover by produceState(cached) {
            if (track != null && cached == null) value = artwork(track, size, root, workRoot != null)
        }
        val bitmap = cover
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), null, modifier.clip(shape), contentScale = ContentScale.Crop)
        } else {
            RecordSleeve(root.ifBlank { track?.album.orEmpty().ifBlank { track?.folder.orEmpty() } },
                modifier.clip(shape))
        }
    }
}

/** Local, stable sleeve for folders with no artwork. No remote image lookup. */
@Composable private fun RecordSleeve(seed: String, modifier: Modifier) {
    val palette = when (seed.hashCode().and(3)) {
        0 -> Color(0xffadcac1) to Color(0xff477867)
        1 -> Color(0xffccc3d5) to Color(0xff665e80)
        2 -> Color(0xffd7bcac) to Color(0xff8f6261)
        else -> Color(0xffbdcfdc) to Color(0xff435f79)
    }
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(palette.first, palette.second)))
        val r = size.minDimension * .4f
        val center = Offset(size.width * .5f, size.height * .5f)
        drawCircle(Color(0xff172522).copy(alpha = .8f), r, center)
        for (i in 1..6) {
            drawCircle(Color.White.copy(alpha = .13f), r * (.43f + i * .081f), center,
                style = Stroke(width = (r * .009f).coerceAtLeast(.8f)))
        }
        drawCircle(palette.first, r * .35f, center)
        drawCircle(Color(0xfff6eedb), r * .075f, center)
    }
}

@Composable internal fun NativePlayerScreen.ListRow(item: NativeRow) {
    val queue=item.identity.isNotEmpty()
    val tile=item.artwork!=null || item.icon==R.drawable.dls_record_cover || item.icon==R.drawable.dls_heart
    val height=when {queue->62;tile->72;item.profile && item.detail.isNotEmpty()->68;item.profile->56;item.trackId.isNotEmpty()->62;else->56}
    Row(Modifier.fillMaxWidth().heightIn(min=height.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min=height.dp)
            .semantics { contentDescription=listOf(item.title,item.detail,item.meta).filter(String::isNotEmpty).joinToString("，") }
            .then(if (item.checked != null) Modifier.toggleable(item.checked, role = Role.Switch) { item.open() }
                else Modifier.clickable(role = Role.Button, onClick = item.open))
            .padding(vertical=if(item.profile) 8.dp else 5.dp),verticalAlignment=Alignment.CenterVertically) {
            if(item.artwork!=null || item.icon==R.drawable.dls_record_cover) { Cover(item.artwork,128,Modifier.size(44.dp));Spacer(Modifier.width(13.dp)) }
            else if(item.icon!=0) {
                Glyph(item.icon,if(tile) 28 else 22,if(item.active || item.icon==R.drawable.dls_heart || item.icon==R.drawable.dls_play) green else muted)
                Spacer(Modifier.width(when { queue -> 9.dp; item.profile -> 14.dp; else -> 13.dp }))
            }
            else if(item.number>0) { Label(item.number.toString().padStart(2,'0'),13, color = muted,modifier=Modifier.width(34.dp)) }
            Column(Modifier.weight(1f)) {
                Label(item.title,if(queue) 14 else 15, color = if(item.active) green else ink, bold = true,lines=item.titleLines)
                if(item.detail.isNotEmpty()) Label(item.detail,if(queue) 12 else 13, color = muted,modifier=Modifier.padding(top=2.dp),lines=item.detailLines)
            }
            Spacer(Modifier.width(5.dp))
            if(item.meta.isNotEmpty()) Label(item.meta,13, color = muted,modifier=Modifier.widthIn(max=114.dp),lines=2)
            if (item.checked != null) {
                Switch(checked = item.checked, onCheckedChange = null)
            } else if(item.chevron || item.profile) {
                Spacer(Modifier.width(14.dp))
                Glyph(R.drawable.dls_right,14,muted)
            }
        }
        item.extra?.let { run -> Tool(item.extraIcon, item.extraLabel, color = muted, run = run) }
    }
}
@Composable internal fun NativePlayerScreen.Rows(rows: List<NativeRow>, id: String, modifier: Modifier=Modifier) {
    scrollHolder.SaveableStateProvider(id) {
        val scrolling=rememberLazyListState()
        LazyColumn(modifier.fillMaxWidth(),state=scrolling,contentPadding=PaddingValues(horizontal=if(sheet) 0.dp else 20.dp, vertical=6.dp)) {
            items(rows.size) { ListRow(rows[it]) }
        }
    }
}
@Composable internal fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = paper, contentColor = ink, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                Spacer(Modifier.size(36.dp, 4.dp).background(muted.copy(alpha = .35f), CircleShape))
            }
        }
    ) {
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), content = content)
    }
}

@Composable internal fun NativePlayerScreen.Header(
    title: String, back: String? = null, isSheet: Boolean = sheet, description: String? = null,
    tools: @Composable RowScope.() -> Unit = {}
) {
    val root = back == null && !isSheet
    val short = windowSizeDp().height < 520.dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = when { isSheet -> 48.dp; root && !short -> 72.dp; else -> 56.dp })
            .padding(horizontal = if (isSheet) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (back != null && !isSheet) Tool(R.drawable.dls_back, back) { if (!back()) host.finish() }
        Label(title, if (root) (if (short) 22 else 26) else 18, bold = true,
            modifier = Modifier.weight(1f).semantics {
                heading()
                if (description != null) contentDescription = description
            }.padding(start = if (root) 12.dp else 0.dp), lines = 1)
        tools()
        if (isSheet) Tool(R.drawable.dls_close, back ?: "关闭面板") { back() }
    }
}
