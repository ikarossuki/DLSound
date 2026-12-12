package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.R

internal enum class Page(val sheet: Boolean = false) {
    Library, External, Player, LyricSearch, RestoreReview, RestoreTrack, Queue(true), Practice(true),
    Track(true), Display(true), Works, Work, Marks, Settings, About, Playback, Subtitles, Appearance,
    VoiceRoots, Files, Licenses, Notices, License
}
internal enum class Section(val title: String,val icon: Int) {
    Works("作品",R.drawable.dls_library), Folders("文件夹",R.drawable.dls_folder), Albums("专辑",R.drawable.dls_disc), Artists("音乐人",R.drawable.dls_headphones),
    Playlists("歌单",R.drawable.dls_queue), Me("我的",R.drawable.dls_person)
}
internal enum class PlayerTab(val title: String) { Info("简介"), Cover("封面"), Lyrics("歌词") }
internal data class Destination(val page: Page, val key: String = "")
internal data class PlayerNavigation(val stack: List<Destination>) {
    val current get() = stack.last()
    private val baseIndex = stack.indexOfLast { !it.page.sheet }
    val base get() = stack[baseIndex]
    val beforeBase get() = stack.getOrNull(baseIndex - 1)?.page
    fun push(page: Destination): PlayerNavigation {
        if (current == page) return this
        // Work and player link to each other. Reuse an existing destination instead
        // of growing a chain of identical players behind the Back button.
        if (page.page == Page.Player || page.page == Page.Work) {
            val previous = stack.indexOfLast { it == page }
            if (previous >= 0) return copy(stack = stack.take(previous + 1))
        }
        return copy(stack = stack + page)
    }
    fun pop() = if(stack.size==1) this else copy(stack=stack.dropLast(1))
    fun lyrics(): PlayerNavigation {
        val player=stack.indexOfLast { it.page==Page.Player }
        return if(player>=0) copy(stack=stack.take(player+1)) else push(Destination(Page.Player))
    }
    companion object {
        fun start(external:Boolean, folder:Boolean, restore:Boolean): PlayerNavigation {
            val root=Destination(if(folder) Page.External else if(external) Page.Player else Page.Library)
            val nav=PlayerNavigation(listOf(root))
            return if(restore) nav.push(Destination(Page.Player)) else nav
        }
    }
}
