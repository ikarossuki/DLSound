package com.github.anrimian.musicplayer.ui.v12

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.subtitles.CueKind
import com.github.anrimian.musicplayer.core.subtitles.ReadingPiece
import com.github.anrimian.musicplayer.core.subtitles.SubtitleMode
import com.github.anrimian.musicplayer.data.listening.BundledNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun customSleepMinutes(text: String): Long? =
    text.takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }?.toLongOrNull()?.takeIf { it in 1..240 }

internal class NativeSettings(private val ui:NativePlayerScreen) {
    private val languages=linkedMapOf(SubtitleMode.JAPANESE to "日文",SubtitleMode.CHINESE to "中文",SubtitleMode.BILINGUAL to "日中双语")
    private val licenses = mapOf(
        "gpl" to ("GNU GPL v3" to BundledNotice.PLAYER),
        "kuromoji" to ("Kuromoji 许可证" to BundledNotice.KUROMOJI),
        "ipadic" to ("IPADIC 词典声明" to BundledNotice.DICTIONARY)
    )
    private var customSleep by mutableStateOf(false)
    private var checking by mutableStateOf(false)
    private var updateMessage by mutableStateOf("")
    private var available by mutableStateOf(false)
    fun languageName()=languages[ui.prefs.language] ?: "日文"
    fun speedLabel()=ui.prefs.speed.toString().removeSuffix(".0")+"×"
    fun orderName()=if(ui.prefs.shuffle) "随机播放" else when(ui.prefs.repeat) { PlaybackRepeat.One->"单曲循环";PlaybackRepeat.All->"列表循环";else->"顺序播放" }
    private fun sleepLabel()=when(ui.state.sleep.mode){ SleepMode.Timer->"${ui.state.sleep.minutes} 分钟";SleepMode.End->"本首结束";else->"关闭" }
    fun speed()=with(ui){
        val values=listOf(.5f,.75f,1f,1.25f,1.5f,2f)
        choose("播放速度",values.map { it.toString().removeSuffix(".0")+"×" },values.indexOf(prefs.speed)){host.speed(values[it])}
    }
    fun order()=with(ui){
        val labels=listOf("顺序播放","列表循环","单曲循环","随机播放")
        choose("播放顺序",labels,labels.indexOf(orderName())) {host.repeatMode(listOf(PlaybackRepeat.Off,PlaybackRepeat.All,PlaybackRepeat.One,PlaybackRepeat.All)[it]);host.shuffle(it==3)}
    }
    fun sleep()=with(ui){
        val presets = listOf(15L, 30L, 60L)
        choose {
            val setting = state.sleep
            val custom = setting.mode == SleepMode.Timer && setting.minutes !in presets
            val labels = listOf("关闭") + presets.map { "$it 分钟" } + listOf("本首结束",
                if (custom) "自定义时长…（${setting.minutes} 分钟）" else "自定义时长…")
            Options("睡眠定时", labels, if (custom) labels.lastIndex else labels.indexOf(sleepLabel())) { index ->
                when (index) {
                    0 -> host.sleep(SleepSetting())
                    in 1..presets.size -> host.sleep(SleepSetting(SleepMode.Timer, presets[index - 1]))
                    labels.lastIndex -> customSleep = true
                    else -> host.sleep(SleepSetting(SleepMode.End))
                }
            }
        }
    }
    @Composable fun SleepDialog() {
        if (!customSleep) return
        var input by rememberSaveable { mutableStateOf(ui.state.sleep.minutes.takeIf { it > 0 }?.toString().orEmpty()) }
        val minutes = customSleepMinutes(input)
        EditorDialog("自定义睡眠时长", { customSleep = false }, minutes != null,
            confirm = {
                minutes?.let { ui.host.sleep(SleepSetting(SleepMode.Timer, it)) }
                customSleep = false
            }, action = "开始定时") {
            OutlinedTextField(input, { input = it }, singleLine = true, label = { Text("分钟") },
                modifier = Modifier.fillMaxWidth(), isError = input.isNotEmpty() && minutes == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Label("请输入 1 到 240 之间的整数", 13, color = muted)
        }
    }

    @Composable fun Profile() = with(ui) {
        Header("我的")
        val marks = state.study.bookmarks
        val recent = marks.maxByOrNull { it.created }
        val reminder = if (recent == null) "从播放器保存时间点或片段" else recent.title + " · " + clock(recent.start)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(panel)
                    .clickable(role = Role.Button) { go(Page.Marks) }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).background(accentPanel, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center) { Glyph(R.drawable.dls_book, 24, green) }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Label("我的书签", 18, bold = true)
                        Label(reminder, 13, color = muted, modifier = Modifier.padding(top = 4.dp), lines = 2)
                    }
                    if (marks.isNotEmpty()) Label(marks.size.toString(), 17, color = green, bold = true, modifier = Modifier.padding(end = 8.dp))
                    Glyph(R.drawable.dls_right, 16, muted)
                }
                Spacer(Modifier.height(16.dp))
            }
            item { ListRow(NativeRow("设置", "播放、字幕与外观", R.drawable.dls_settings,
                profile = true) { go(Page.Settings) }) }
            item { ListRow(NativeRow("关于 DL Sound", "版本、更新与开源许可", R.drawable.dls_info,
                profile = true) { go(Page.About) }) }
        }
    }

    @Composable private fun Appearance() = with(ui) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Label("主题", 16, bold = true)
            Segments(PlayerTheme.entries.map { it.label }, prefs.theme.ordinal, Modifier.fillMaxWidth()) {
                host.theme(PlayerTheme.entries[it])
            }
            Spacer(Modifier.height(6.dp))
            Label("界面模式", 16, bold = true)
            LayoutMode.entries.forEach { mode ->
                val active = prefs.layoutMode == mode
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (active) panel else paper)
                    .selectable(active, role = Role.RadioButton) { host.setLayout(mode) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label(mode.label, 15, color = if (active) green else ink, bold = true)
                        Label(if (mode == LayoutMode.Voice) "从作品库继续收听，按声优或社团找作品。"
                            else "从文件夹开始，底部保留专辑与音乐人。作品库在文件夹的更多操作里。",
                            13, color = muted, modifier = Modifier.padding(top = 6.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    RadioButton(selected = active, onClick = null)
                }
            }
        }
    }

    @Composable fun Show(dest:Destination)=with(ui) {
        val page=dest.page
        val title=when(page){Page.Settings->"设置";Page.Playback->"播放";Page.Display->"字幕显示";Page.Subtitles->"字幕与读音";Page.Appearance->"外观";
            Page.Files->"文件与曲库";Page.Track->"本曲字幕";Page.About->"关于 DL Sound";Page.Licenses->"开源许可";Page.Notices->"第三方声明";else->licenses[dest.key]?.first.orEmpty()}
        Header(title,"返回上一页")
        if (page == Page.Appearance) { Appearance(); return@with }
        val theme=prefs.theme.label
        var offsetKey by remember { mutableStateOf<String?>(null) }
        offsetKey?.let { key ->
            var value by remember(key){mutableFloatStateOf(state.subtitles.offset.toFloat())}
            AlertDialog(modifier = Modifier.padding(horizontal = 14.dp), onDismissRequest={offsetKey=null},title={Label("字幕偏移",18)},text={Column{
                Label("${value.toLong()} ms", 15)
                Box(Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = "字幕偏移"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, -5000f..5000f, 99)
                    setProgress { target ->
                        value = (target.coerceIn(-5000f,5000f) / 100).toInt() * 100f
                        host.setSubtitleOffset(key,value.toLong())
                        true
                    }
                }) {
                    Slider(value, { value = (it / 100).toInt() * 100f }, valueRange = -5000f..5000f,
                        onValueChangeFinished = { host.setSubtitleOffset(key,value.toLong()) })
                }
                Label("正值让本曲字幕晚出现，负值让字幕提前。",14)
            }},confirmButton={TextButton(onClick={offsetKey=null}){Label("完成", 15)}},dismissButton={TextButton(onClick={host.setSubtitleOffset(key,0);offsetKey=null}){Label("重置为 0 ms", 15)}})
        }
        val scope=rememberCoroutineScope()
        fun row(name:String,detail:String="",meta:String="",icon:Int=0,run:()->Unit)=NativeRow(name,detail,icon,meta,profile=true,titleLines=2,open=run)
        fun toggle(title: String, checked: Boolean, description: String = "", action: () -> Unit) =
            NativeRow(title, description, profile = true, titleLines = 2, checked = checked, open = action)
        val items=mutableListOf<NativeRow>()
        when(page) {

            Page.Settings -> {
                items+=row("播放","均衡器、速度与定时",speedLabel(),R.drawable.dls_volume){go(Page.Playback)}
                items+=row("字幕与读音","语言与假名",languageName(),R.drawable.dls_languages){go(Page.Subtitles)}
                items+=row("外观","主题与界面模式",meta=theme,icon=R.drawable.dls_appearance){go(Page.Appearance)}
                items+=row("文件与曲库","媒体权限、字幕目录与备份",icon=R.drawable.dls_folder){go(Page.Files)}
            }
            Page.Playback -> {
                items+=row("均衡器",icon=R.drawable.dls_sliders){host.equalizer()}
                items+=row("播放速度",meta=speedLabel(),icon=R.drawable.dls_clock){speed()}
                items+=row("播放顺序",meta=orderName(),icon=R.drawable.dls_repeat){order()}
                items+=row("睡眠定时",meta=sleepLabel(),icon=R.drawable.dls_clock){sleep()}
            }
            Page.Subtitles,Page.Display -> {
                Column(Modifier.fillMaxWidth().padding(horizontal = if (sheet) 0.dp else 20.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(18.dp)).background(panel).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if(prefs.language!=SubtitleMode.CHINESE) {
                        val tint=ink.toArgb()
                        AndroidView(factory={android.widget.TextView(it)},update={label ->
                            label.textSize=prefs.font.toFloat();label.setTextColor(tint)
                            label.text=rubyText(listOf(ReadingPiece("明日",0,"あした"),ReadingPiece("、また。",2)),prefs.ruby,prefs.rubyScale)
                        })
                    }
                    if(prefs.language!=SubtitleMode.JAPANESE) Label("明天见。",16, color = muted)
                }
                items+=row("字幕语言",meta=languageName()){choose("字幕语言",languages.values.toList(),languages.keys.indexOf(prefs.language)){host.language(languages.keys.elementAt(it))}}
                val ruby=prefs.ruby
                items+=toggle("显示读音", ruby){host.ruby(!ruby)}
                val font=prefs.font
                items+=row("字幕字号",meta="$font sp"){val opts=listOf(16,18,20,23,24,28,32,40); choose("字幕字号",opts.map { "$it sp" },opts.indexOf(font)){host.font(opts[it])}}
                val scale=prefs.rubyScale
                items+=row("读音大小",meta="${Math.round(scale*100)}%"){val opts=listOf(.34,.42,.55);choose("读音大小",listOf("小","标准","大"),opts.indexOfFirst { kotlin.math.abs(it-scale)<.01 }){host.rubyScale(opts[it].toFloat())}}
                items+=toggle("歌词页保持常亮",prefs.keepScreenOn,"仅在歌词页播放时生效"){host.keepScreenOn(!prefs.keepScreenOn)}
                val depth=prefs.depth
                items+=toggle("立体歌词", depth){host.depth(!depth)}
            }
            Page.Track -> {
                val t=current
                if(t==null){Block("请先打开音轨");return@with}
                val source = learning.subtitleName.ifBlank { host.getString(learning.subtitleStatus) }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(16.dp))
                    .background(panel).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(t, 144, Modifier.size(44.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Label(t.title, 15, bold = true, lines = 1)
                        Label(source, 13, color = muted, lines = 2)
                    }
                }
                if (host.ownsSubtitle(t.id) && learning.document?.cues?.any {
                    it.kind == com.github.anrimian.musicplayer.core.subtitles.CueKind.DIALOGUE
                } == true) items += row("查找台词", icon=R.drawable.dls_search) { go(Page.LyricSearch,t.id) }
                items+=row("配对日文和中文字幕",icon=R.drawable.dls_folder){host.selectPair()}
                if(state.subtitles.pairRule) items+=row("取消本目录双字幕规则"){host.clearSubtitleRule()}
                items+=row("导入字幕",icon=R.drawable.dls_book){host.selectSubtitle()}
                if (state.subtitles.manual) items += row("恢复自动匹配") { host.automaticSubtitles() }
                items+=row("个人读音","修正当前句",icon=R.drawable.dls_languages){host.correctReading(state.subtitles.key)}
                items+=row("字幕偏移",icon=R.drawable.dls_clock,meta="${state.subtitles.offset} ms"){if(state.subtitles.key.isBlank()) host.error("当前音轨没有可校准的字幕") else offsetKey=state.subtitles.key}
            }
            Page.Files -> {
                items+=row("音声根目录","管理授权目录与扫描",state.library.roots.entries.size.toString(),R.drawable.dls_folder){go(Page.VoiceRoots)}
                items+=row("音乐库访问","读取设备中的音频",if(state.environment.mediaPermission) "已允许" else "未授权"){host.requestMedia()}
                if(state.environment.videoOptional) items+=row("视频容器音频","浏览 MP4 等视频文件中的音频",if(state.environment.videoGranted) "已允许" else "未授权"){host.requestVideo()}
                items+=row("字幕目录","匹配同目录的字幕",if(state.environment.treeGranted) "已选择" else "选择目录"){host.requestSubtitleDirectory()}
                items+=row("导出备份","续听、书签、作品资料、歌单、收藏、偏好与字幕修正"){host.exportBackup()}
                items+=row("恢复备份","先放好音频，再选择备份文件"){host.importBackup()}
            }
            Page.About -> {
                Column(Modifier.fillMaxWidth().padding(20.dp).background(panel, RoundedCornerShape(20.dp)).padding(22.dp)) {
                    Glyph(R.drawable.dls_headphones, 32, green)
                    Label("DL Sound", 24, bold = true, modifier = Modifier.padding(top = 10.dp))
                    Label(state.environment.appVersion + " · " + state.environment.buildKind + " · " +
                        state.environment.buildCode, 14, color = muted)
                }
                items += row("检查更新", updateMessage, icon = R.drawable.dls_info) {
                    if (!checking) scope.launch {
                        checking = true
                        available = false
                        updateMessage = "正在检查更新…"
                        try {
                            val result = host.checkUpdate()
                            available = result?.newer == true
                            updateMessage = when {
                                result == null -> "GitHub 暂未提供公开发行版。"
                                result.newer -> "发现新版本 ${result.latestTag}"
                                '-' in state.environment.appVersion -> "当前为开发版本，最新正式版为 ${result.latestTag}。"
                                else -> "当前已是最新版本。"
                            }
                        } catch (cancelled: CancellationException) {
                            updateMessage = ""
                            throw cancelled
                        } catch (failure: Exception) {
                            updateMessage = "无法获取版本信息，请稍后重试。"
                        } finally {
                            checking = false
                        }
                    }
                }
                if(available) items+=row("前往 GitHub 下载"){host.openRelease()}
                items+=row("开源许可"){go(Page.Licenses)};items+=row("第三方声明"){go(Page.Notices)}
            }
            Page.Licenses -> {items+=row("DL Sound 与上游播放器","GNU GPL v3"){go(Page.License,"gpl")};items+=row("Kuromoji","Apache License 2.0"){go(Page.License,"kuromoji")}}
            Page.Notices -> items+=row("IPADIC 词典","词典数据与声明"){go(Page.License,"ipadic")}
            Page.License -> {
                val notice = licenses[dest.key]?.second ?: return@with
                val body by produceState("正在打开…", notice) {
                    value = try {
                        host.readNotice(notice)
                    } catch (failure: java.io.IOException) {
                        "无法读取内置声明。"
                    }
                }
                val paragraphs = remember(body) { noticeParagraphs(body) }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(paragraphs) { paragraph ->
                        SelectionContainer {
                            if (paragraph.heading) Label(paragraph.text, 16, bold = true,
                                modifier = Modifier.semantics { heading() })
                            else Label(paragraph.text, 14, color = muted)
                        }
                    }
                }
                return@with
            }
            else -> Unit
        }
        Rows(items,"profile/"+page)
    }
}
