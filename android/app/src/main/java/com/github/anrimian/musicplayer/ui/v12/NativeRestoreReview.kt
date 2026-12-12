package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.github.anrimian.musicplayer.data.listening.LocalBackupTrack

@Composable internal fun NativePlayerScreen.RestorePage(dest: Destination) {
    val reviewing = dest.page == Page.RestoreReview
    Header(if (reviewing) "备份音轨匹配" else "选择本地音轨", if (reviewing) "返回文件与曲库" else "返回匹配结果")
    val matches = state.restore
    if (matches == null) {
        if (!host.backups.hasRestoreDraft) {
            Block("这份备份已处理完毕，可以返回文件与曲库。")
            return
        }
        Block("正在读取匹配记录…")
        LaunchedEffect(state.library.loading, state.library.error, state.environment.mediaPermission) {
            host.backups.resumeRestore()
        }
        return
    }
    if (reviewing) {
        val missing = matches.unresolved
        val summary = if (missing.isEmpty()) "音轨已全部匹配，可以恢复备份。"
            else "已匹配 ${matches.tracks.size - missing.size} 首，还有 ${missing.size} 首待确认。涉及这些音轨的歌单会在补选后按原顺序恢复。"
        Column(Modifier.fillMaxSize()) {
            val scroll = rememberLazyListState()
            LazyColumn(Modifier.weight(1f), state = scroll) {
                item { Block(summary) }
                items(matches.review, key = { it.key }) { match ->
                    val label = when {
                        match.chosen != null -> "已选择"
                        match.candidates.isEmpty() -> "未找到"
                        else -> "多个匹配"
                    }
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        ListRow(NativeRow(match.name, match.chosen?.path ?: match.path, meta = label,
                            profile = true, titleLines = 2, detailLines = Int.MAX_VALUE) {
                            go(Page.RestoreTrack, match.key)
                        })
                    }
                }
            }
            Control(if (missing.isEmpty()) "完成恢复" else "恢复已匹配项",
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), true,
                run = host.backups::finishRestore)
        }
        return
    }
    val match = matches.tracks.find { it.key == dest.key } ?: return
    val keyboard = LocalSoftwareKeyboardController.current
    var query by rememberSaveable(match.key) { mutableStateOf("") }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 300.dp
        Column {
            val source = "备份中的音轨\n" + match.path.ifBlank { match.name }
            if (!compact) Label(source, 14, color = muted, lines = 4,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            Field(query, { query = it }, "文件名、作品名或目录",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics { stateDescription = source })
            val rows = remember(query, match, matches, shelf, catalog) {
                val term = query.trim()
                val tracks = if (term.isNotEmpty() || match.candidates.isEmpty()) matches.local else match.candidates
                tracks.mapNotNull { track ->
                    val label = backupTrackTitle(track)
                    if (!label.contains(term, true) && !track.path.contains(term, true)) return@mapNotNull null
                    NativeRow(label, track.path, meta = clock(track.duration), profile = true,
                        active = match.chosen == track, titleLines = 3, detailLines = Int.MAX_VALUE) {
                        keyboard?.hide()
                        host.backups.chooseBackupTrack(match.key, track)
                    }
                }
            }
            val scroll = rememberLazyListState()
            LaunchedEffect(query) { scroll.scrollToItem(0) }
            LazyColumn(state = scroll) {
                if (!compact || rows.isEmpty()) item {
                    Block(when {
                        rows.isEmpty() -> "没有找到本地音轨"
                        query.isBlank() && match.candidates.isNotEmpty() -> "可能匹配的音轨 · ${rows.size}"
                        else -> "本地曲库 · ${rows.size}"
                    })
                }
                items(rows.size) { index -> Box(Modifier.padding(horizontal = 20.dp)) { ListRow(rows[index]) } }
            }
        }
    }
}

// Identically named tracks in different editions need to be distinguishable before selection.
private fun NativePlayerScreen.backupTrackTitle(track: LocalBackupTrack): String {
    val plan = shelf.locate(catalog.visibleId(track.id.toString()))
    val work = plan?.entry?.work?.name ?: track.folder.substringAfterLast('/')
    return listOf(track.name, plan?.edition.orEmpty(), work).filter(String::isNotBlank).joinToString(" · ")
}
