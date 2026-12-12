package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.ListeningPlan
import com.github.anrimian.musicplayer.core.library.ShelfWork

@Composable internal fun NativePlayerScreen.WorkCover(track: AudioTrack?, root: String, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val size = with(LocalDensity.current) { maxWidth.roundToPx().coerceIn(1, 1280) }
        Cover(track, size, Modifier.fillMaxSize(), root, radius = 15.dp)
    }
}

@Composable internal fun NativePlayerScreen.WorkCard(entry: ShelfWork) {
    val work = entry.work
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
            .clickable(role = Role.Button) { go(Page.Work, work.key) }.padding(bottom = 5.dp)
    ) {
        WorkCover(entry.cover, work.key, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
        Label(work.name, 16, bold = true, lines = 2, modifier = Modifier.padding(start = 2.dp, top = 9.dp, end = 2.dp))
        val detail = when {
            entry.tracks.isEmpty() -> "待重新关联"
            entry.credits.isNotBlank() -> entry.credits
            entry.number.isNotBlank() && entry.number != work.name -> entry.number
            else -> "${entry.tracks.size} 首音轨"
        }
        Label(detail, 13, color = muted, lines = 1, modifier = Modifier.padding(start = 2.dp, top = 2.dp, end = 2.dp))
    }
}

/** The current work doubles as the mini player until it leaves the viewport. */
@Composable internal fun NativePlayerScreen.ContinueCard(plan: ListeningPlan, resume: () -> Unit) {
    val work = plan.entry.work
    val currentWork = current?.let(::edition)?.track?.id == plan.track.id
    val active = currentWork && transport.playing
    val action = if (active) "正在播放" else "继续收听"
    val player = "打开播放器，${plan.track.title}，${work.name}"
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(panel)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        val narrow = maxWidth < 305.dp
        val art = if (narrow) 94.dp else 120.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val cover = if (currentWork) Modifier.semantics { contentDescription = player }
                .clickable(role = Role.Button) { openPlayer(tab) }
            else Modifier.clickable(role = Role.Button) { go(Page.Work, work.key) }
            WorkCover(plan.track, work.key, Modifier.size(art).clip(RoundedCornerShape(15.dp)).then(cover))
            Column(
                Modifier.weight(1f).semantics { contentDescription = "$action，${work.name}，${plan.track.title}" }
                    .clickable(role = Role.Button, onClick = resume)
                    .padding(start = if (narrow) 10.dp else 15.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!narrow) {
                        Glyph(R.drawable.dls_headphones, 16, green)
                        Spacer(Modifier.width(6.dp))
                    }
                    Label(action, 13, color = green, bold = true, lines = 1)
                }
                Label(work.name, if (narrow) 17 else 19, bold = true, lines = 1,
                    modifier = Modifier.padding(top = 6.dp))
                Label(listOf(plan.track.title, plan.edition).filter(String::isNotBlank).joinToString(" · "),
                    13, color = muted, lines = 1)
                Spacer(Modifier.height(11.dp))
                ListeningProgress(plan, active, narrow)
            }
            Column(Modifier.heightIn(min = art), verticalArrangement = if (currentWork) Arrangement.SpaceBetween else Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (currentWork) Tool(R.drawable.dls_queue, "打开播放队列", color = muted) { go(Page.Queue) }
                Tool(if (active) R.drawable.dls_pause else R.drawable.dls_play_solid,
                    if (active) "暂停" else "播放", Modifier.background(green, CircleShape), color = onAccent) {
                    if (active) host.togglePlayback() else resume()
                }
            }
        }
    }
}

@Composable private fun NativePlayerScreen.ListeningProgress(plan: ListeningPlan, active: Boolean, narrow: Boolean) {
    val elapsed = if (active) host.uiModel.position.collectAsState().value else plan.positionMs
    val duration = plan.track.duration
    val fraction = (elapsed.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(muted.copy(alpha = .2f))) {
        Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(green))
    }
    val text = if (narrow || duration <= 0L) clock(elapsed) else clock(elapsed) + " / " + clock(duration)
    Label(text, 12, color = muted, modifier = Modifier.padding(top = 5.dp), lines = 1)
}
