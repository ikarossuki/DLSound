package com.github.anrimian.musicplayer.core.library

fun workVersions(dir:LibraryDirectory?,roots:Set<String>, order:Comparator<AudioTrack>):Map<String,List<AudioTrack>> {
    if(dir==null) return emptyMap()
    val result=linkedMapOf<String,List<AudioTrack>>()
    if(dir.tracks.isNotEmpty()) result[""]=dir.tracks.sortedWith(order)
    fun collect(node:LibraryDirectory,out:MutableList<AudioTrack>){
        if(node.path in roots) return
        out+=node.tracks;node.children.values.forEach {collect(it,out)}
    }
    dir.children.values.forEach {child->
        val tracks=mutableListOf<AudioTrack>();collect(child,tracks)
        if(tracks.isNotEmpty()) result[child.name]=tracks.sortedWith(order)
    }
    return result
}
