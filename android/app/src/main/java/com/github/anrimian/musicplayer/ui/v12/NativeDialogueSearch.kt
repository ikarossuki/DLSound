package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.github.anrimian.musicplayer.core.subtitles.DialogueSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun NativePlayerScreen.DialogueSearchPage(owner: String, previous: Page?) {
    Header("查找台词", if (previous == Page.Track) "返回本曲字幕" else "返回歌词")
    val document = learning.document
    if (owner != current?.id || document == null || !host.ownsSubtitle(owner)) {
        Block("当前音轨或字幕已变化，请返回重新查找。")
        return
    }

    var query by rememberSaveable { mutableStateOf("") }
    Field(query, { query = it }, "搜索日文或中文台词",
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), focus = true)

    val index = remember(document) { mutableStateOf<DialogueSearch?>(null) }
    LaunchedEffect(document) {
        index.value = withContext(Dispatchers.Default) { DialogueSearch(document) }
    }
    val results = remember(document, query) { mutableStateOf<List<DialogueSearch.Hit>?>(null) }
    val lookup = index.value
    LaunchedEffect(lookup, query) {
        if (lookup != null && query.isNotBlank()) {
            results.value = withContext(Dispatchers.Default) { lookup.find(query) }
        }
    }
    val hits = results.value
    Block(when {
        query.isBlank() -> "输入关键词查找本曲台词"
        hits == null -> "正在查找…"
        hits.isEmpty() -> "没有找到匹配的台词"
        else -> "找到 ${hits.size} 句"
    })
    val scrolling = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(query) { scrolling.scrollToItem(0) }
    LazyColumn(state = scrolling, contentPadding = PaddingValues(horizontal = 20.dp)) {
        items(hits.orEmpty()) { hit ->
            ListRow(NativeRow(hit.text, hit.context, meta = clock(hit.cue.startMs), profile = true, titleLines = 3) {
                if (host.seekDialogue(owner,document,hit.cue.id)) {
                    keyboard?.hide()
                    returnToLyrics()
                } else host.error("音轨或字幕已变化，请重新查找")
            })
        }
    }
}
