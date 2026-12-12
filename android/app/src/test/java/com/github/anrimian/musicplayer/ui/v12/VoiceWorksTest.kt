package com.github.anrimian.musicplayer.ui.v12

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class VoiceWorksTest {
    @Test fun japaneseAndAsciiCredits() {
        assertEquals(DirectoryMetadata("作品名","RJ123456","社团名","声优A、声优B"),
            VoiceWorks.parse("[社团名] 作品名 (CV.声优A、声优B) [RJ123456]"))
        assertEquals(DirectoryMetadata("タイトル","RJ01234567","社団","甲，乙"),
            VoiceWorks.parse("RJ01234567 【社団】タイトル（CV：甲，乙）"))
    }
    @Test fun plainTitlesUnknownBracketsAndRatingArePreserved() {
        assertEquals("冬の海（前編）",VoiceWorks.parse("冬の海（前編）").title)
        assertEquals("",VoiceWorks.parse("[R18] タイトル").circle)
        assertEquals("【題名】",VoiceWorks.parse("【題名】").title)
        assertEquals("RJ123456",VoiceWorks.parse("[RJ123456]").title)
    }
    @Test fun manualFieldsIncludingEmptyCreditsWin() {
        val path="/音声/[社团] 声音 (CV.A) RJ123456"
        val manual=Work(path,"我的标题","","", "WAV")
        assertSame(manual,VoiceWorks.work(path,manual))
        assertEquals("A",VoiceWorks.work(path).actor)
    }
    @Test fun imagesUsePriorityCaseInsensitiveAndNaturalNumericOrder() {
        val files=listOf("00.jpeg","JACKET.PNG","02main.jpg","x_img_main.webp","FRONT.JPEG","Folder.png","Cover.WEBP")
        files.indices.forEach {i->assertEquals(files[files.lastIndex-i],CoverNames.choose(files.dropLast(i)))}
        assertEquals("絵2.jpg",CoverNames.choose(listOf("絵10.JPG","絵2.jpg","Cover.gif","front.mp4")))
        assertNull(CoverNames.choose(listOf(".nomedia","main.txt","cover.pdf")))
    }
    @Test fun grantsAndStoragePathsResolveToSameFile() {
        val path="/storage/emulated/0/音声/A+B/01.wav"
        assertEquals("/storage/emulated/0/音声/A+B",libraryFolderPath("storage/emulated/0/音声/A+B/"))
        assertEquals("/storage/emulated/0/音声/A+B",libraryFolderPath("sdcard/音声/A+B"))
        assertEquals(path,canonicalTrackSource("content://com.android.externalstorage.documents/tree/primary%3A/document/primary%3A%E9%9F%B3%E5%A3%B0%2FA%2BB%2F01.wav"))
        assertEquals(path,canonicalTrackSource("/sdcard/音声/A+B/01.wav"))
        assertEquals("/storage/ABCD-0000/A/a.mp3",canonicalTrackSource("content://com.android.externalstorage.documents/document/ABCD-0000%3AA%2Fa.mp3"))
        val opaque="content://other/document/42"
        assertEquals(opaque,canonicalTrackSource(opaque))
    }
    private fun track(id:String,folder:String,name:String)=NativeAudio(id,name,"",1000,folder=folder,fileName=name)
    @Test fun mergedTrackRetainsTheGrantAndDoesNotMergeOtherVersions() {
        val media=track("1","/sdcard/Sound/A","01.wav")
        val saf=media.copy(id="2",folder="/storage/emulated/0/Sound/A",voiceWork="/storage/emulated/0/Sound")
        val b=saf.copy(id="3",folder="/storage/emulated/0/Sound/B")
        assertEquals(listOf(saf,b),mergeVoiceTracks(listOf(media,saf,b)))
    }
    @Test fun fusionDoesNotDropUnrelatedMediaRowsAndAliasesOldPlaylistIds() {
        val one=track("10","/same","a.wav")
        val two=one.copy(id="11")
        assertEquals(listOf(one,two),mergeVoiceTracks(listOf(one,two)))
        val document=two.copy(voiceWork="/same")
        val catalog=NativeCatalog(listOf(document),listOf(one,document))
        assertEquals(11L,catalog.aliases[10L])
        assertEquals(one,catalog.byId["10"])
    }
    @Test fun collectionDirectChildrenBecomeWorksAndNestedRjWins() {
        assertEquals("/音声/甲",VoiceWorks.rootFor("/音声","/音声/甲/WAV",false,false))
        assertEquals("/音声/合集/RJ123456",VoiceWorks.rootFor("/音声","/音声/合集/RJ123456/A",false,false))
        assertEquals("/音声/RJ123456",VoiceWorks.rootFor("/音声/RJ123456","/音声/RJ123456/A",false,false))
    }
    @Test fun rootAudioAndFormatVariantsCanFormOneWork() {
        assertEquals("/甲",VoiceWorks.rootFor("/甲","/甲",true,false))
        assertEquals("/甲",VoiceWorks.rootFor("/甲","/甲/MP3",false,true))
        assertTrue(VoiceWorks.versionName("WAV"))
    }
    @Test fun versionQueuesExcludeNestedWorksAndRetainRootTracks() {
        val root=NativeDirectory("甲","/甲","")
        val wav=NativeDirectory("WAV","/甲/WAV",root.path)
        val nested=NativeDirectory("RJ999999","/甲/WAV/RJ999999",wav.path)
        root.children[wav.name]=wav
        wav.children[nested.name]=nested
        root.tracks+=track("1",root.path,"03.mp3")
        wav.tracks+=listOf(track("3",wav.path,"02.wav"),track("2",wav.path,"01.wav"))
        nested.tracks+=track("4",nested.path,"01.wav")
        val versions=workVersions(root,setOf(root.path,nested.path),compareBy {it.fileName})
        assertEquals(listOf("1"),versions.getValue("").map {it.id})
        assertEquals(listOf("2","3"),versions.getValue("WAV").map {it.id})
    }
    @Test fun layoutNavigationPreservesCommonTabsAndRehomesHiddenTabs() {
        assertEquals(listOf("作品","文件夹","歌单","我的"),LayoutMode.Voice.sections.map {it.title})
        assertEquals(listOf("文件夹","专辑","音乐人","歌单","我的"),LayoutMode.Classic.sections.map {it.title})
        assertEquals(Section.Works,LayoutMode.Voice.visible(Section.Artists))
        assertEquals(Section.Folders,LayoutMode.Classic.visible(Section.Works))
        assertEquals(Section.Playlists,LayoutMode.Classic.visible(Section.Playlists))
    }
    @Test fun layoutIsOptionalInPortablePreferences() {
        assertEquals(LayoutMode.Voice,LayoutMode.from(null))
        assertEquals(LayoutMode.Classic,LayoutMode.Classic.restored(JSONObject("""{"font":24}""")))
        LayoutMode.entries.forEach {mode->
            val json=PlayerPreferences(layoutMode=mode).backup()
            assertEquals(mode.id,json.getString("layoutMode"))
            assertEquals(mode,LayoutMode.Voice.restored(json))
        }
    }
}
