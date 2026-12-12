package com.github.anrimian.musicplayer.ui.v12

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.Bookmark
import com.github.anrimian.musicplayer.core.library.BrowserLocation
import com.github.anrimian.musicplayer.core.library.LibrarySort
import com.github.anrimian.musicplayer.core.library.Work
import com.github.anrimian.musicplayer.core.library.WorkPosition
import com.github.anrimian.musicplayer.core.subtitles.CueKind
import com.github.anrimian.musicplayer.core.subtitles.SubtitleDocument
import com.github.anrimian.musicplayer.core.subtitles.SubtitleMode
import com.github.anrimian.musicplayer.core.subtitles.practiceSentences
import com.github.anrimian.musicplayer.data.listening.BackupSnapshot
import com.github.anrimian.musicplayer.data.listening.BundledNotice
import com.github.anrimian.musicplayer.data.listening.LearningFile
import com.github.anrimian.musicplayer.data.listening.LegacyUiPreferences
import com.github.anrimian.musicplayer.data.listening.library
import com.github.anrimian.musicplayer.data.listening.save
import com.github.anrimian.musicplayer.data.utils.Permissions
import com.github.anrimian.musicplayer.di.listening.ListeningGraph
import com.github.anrimian.musicplayer.domain.interactors.player.PlayerType
import com.github.anrimian.musicplayer.domain.interactors.player.PracticeRequest
import com.github.anrimian.musicplayer.domain.models.player.PlayerState
import com.github.anrimian.musicplayer.ui.learning.*
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.Disposable
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** APK-only presentation. All playback/queue/library/subtitle state remains in Android. */
open class PlayerV12Activity : AppCompatActivity() {
    protected open val externalView = false
    protected open val folderView = false
    protected open val restoreExternal = false
    internal val restoresExternal get() = restoreExternal
    private var externalSpeed = 1f
    private var externalRepeat = 0
    private val graph by lazy { ListeningGraph(application) }
    private val player get() = graph.player
    private val playbackType get() = if (externalView) PlayerType.EXTERNAL else PlayerType.LIBRARY
    private val timer get() = graph.timer
    private val subscriptions = CompositeDisposable()
    private lateinit var screen: NativePlayerScreen
    private lateinit var model: LearningViewModel
    private val store get() = graph.store
    private val appInfo by lazy { packageManager.getPackageInfo(packageName, 0) }
    private val preferences get() = graph.settings
    internal val layoutMode get() = LayoutMode.from(preferences.layout)
    private val libraryBinding = lazy {
        LibrarySession(uiModel, graph.catalog, graph.listening, graph.roots, store.folderPositions,
            player, graph.scanner, graph.service, lifecycleScope,
            mediaAllowed = { Permissions.hasFilePermission(this) },
            onScanned = { model.refreshLibraryFile(); publishPermission() },
            notify = ::error)
    }
    private val library by libraryBinding
    private val voicePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            graph.roots.add(uri)
            refreshVoiceRoots()
        }.onFailure { error("未能保存目录读取权限") }
    }
    internal fun pickVoiceRoot() = voicePicker.launch(null)
    internal fun removeVoiceRoot(uri: String) {
        graph.roots.remove(uri)
        refreshVoiceRoots()
    }
    internal fun refreshVoiceRoots() { if (!externalView) library.scan() }
    internal fun setLayout(mode: LayoutMode) {
        preferences.layout = mode.id
        publishPreferences()
        screen.layoutChanged(mode)
    }
    internal val uiModel: PlayerViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>) = PlayerViewModel(graph.resume) as T
        }
    }
    private val state get() = uiModel.state.value
    private val transport get() = uiModel.transport.value
    private val tracks get() = library.tracks
    internal fun backupSnapshot() = BackupSnapshot(state.library.catalog, tracks)
    private var positionUpdates: Disposable? = null
    internal val learning get() = model.state.value
    internal val learningFlow get() = model.state
    internal val isExternal get() = externalView
    internal val isFolderPlayer get() = folderView
    private fun loadBrowser() {
        val location = preferences.browser
        uiModel.library { it.copy(browser = location) }
    }
    internal fun saveBrowser(tree: Boolean, path: String) {
        val location = BrowserLocation(tree, path)
        preferences.browser = location
        uiModel.library { it.copy(browser = location) }
    }
    internal fun refreshStudy() = uiModel.update { it.copy(study = store.study.library()) }
    internal fun saveWork(work: Work) = saveStudy { store.study.save(work) }
    internal fun saveMark(mark: Bookmark) = saveStudy { store.study.save(mark) }
    internal fun deleteMark(key: String) = saveStudy { store.study.update("bookmarks",key,null,false) }
    private fun saveStudy(write: () -> Boolean): Boolean = runCatching {
        check(write()) { "未能保存" }
        refreshStudy()
        true
    }.onFailure { error(it.localizedMessage ?: "未能保存") }.getOrDefault(false)
    private var pickingTrack: String? = null
    private var lastDocument: SubtitleDocument? = null
    private var lastNotice = 0

    private val mediaPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        preferences.recordPermissions(grants)
        publishPermission(); if (!externalView && Permissions.hasFilePermission(this)) { library.start() }
    }
    internal val backups: PlayerBackupFlow by lazy { PlayerBackupFlow(this, graph.backups, screen) {
        openBackup.launch(arrayOf("application/json","text/plain","application/octet-stream"))
    } }
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> backups.exportTo(uri) }
    internal fun requireBackupCatalog() = library.requireReady()
    internal suspend fun liveBackupPosition(): WorkPosition? {
            val activeId = library.current?.id
            return if (activeId != null && transport.playing &&
                graph.coordinator.isPlayingLibrarySource(activeId)) {
                val ms = player.getTrackPosition().await()
                if (ms >= 0 && graph.coordinator.isPlayingLibrarySource(activeId))
                    WorkPosition(activeId.toString(), ms)
                else null
            } else null
    }
    internal fun reloadRestoredData() {
        publishPreferences(); publishOffset(); model.reloadSubtitle()
        refreshStudy(); loadBrowser()
    }
    private val replacementAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && externalView && !folderView) {
            runCatching { retain(uri) }
            intent.data = uri
            model.openIncoming(uri)
        }
    }
    internal fun chooseIncomingAudio() = replacementAudio.launch(arrayOf("audio/*", "video/mp4"))
    internal fun requestSubtitleDirectory() = treePicker.launch(learning.track?.parentDocument)
    private val openBackup=registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) backups.reviewBackup(it) }
    private val treePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            model.chooseTree(uri); publishPermission()
        }.onFailure { error("目录授权失败，请重新选择") }
    }
    private val audioFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            retain(uri)
            preferences.lastAudioTree = uri.toString()
            startActivity(Intent(this, FolderPlayerActivity::class.java).setData(uri))
        }.onFailure { error("无法打开音频目录，请重新选择") }
    }
    private var pairTrack: String? = null
    private var pairJa: Uri? = null
    private var applyPairRule = false
    private fun retain(uri:Uri) = contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    private val subtitleTypes = arrayOf("text/*", "application/x-subrip", "application/srt", "application/lrc", "application/x-lrc", "application/octet-stream")
    private val chinesePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { zh ->
        val track = pairTrack
        val ja = pairJa
        pairTrack = null
        pairJa = null
        if (zh != null && track != null && ja != null) lifecycleScope.launch {
            try { retain(zh); model.selectPair(track,ja,zh,applyPairRule) }
            catch(e:Exception) { error("双字幕未保存：" + (e.localizedMessage ?: "文件不可读")) }
        }
    }
    private val japanesePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { ja ->
        if (ja == null) pairTrack = null
        else runCatching {
            retain(ja); pairJa = ja
            screen.confirm("选择中文字幕", "日文字幕已选好。接下来选择对应的中文文件。", "选择中文文件") {
                chinesePicker.launch(subtitleTypes)
            }
        }.onFailure { error("无法读取所选字幕") }
    }
    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pickingTrack; pickingTrack = null
        if (uri != null && target != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            model.selectSubtitle(uri, target)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.HimitsuTheme)
        super.onCreate(savedInstanceState)
        if (!timer.isEndOfTrack()) preferences.previousRepeat?.let { previous ->
            if (player.getRepeatMode() == 3) player.setRepeatMode(previous)
            preferences.previousRepeat = null
        }
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST") return graph.learning(!externalView, externalView && !folderView && !restoreExternal, folderView && !restoreExternal) as T
            }
        })[LearningViewModel::class.java]
        if (folderView && !restoreExternal) {
            if (model.state.value.folder == null) intent.data?.let(model::browseTree)
        } else if (externalView && model.state.value.track == null) intent.data?.let(model::openIncoming)
        pairTrack = savedInstanceState?.getString("pairTrack")
        pairJa = savedInstanceState?.getString("pairJa")?.let(Uri::parse)
        applyPairRule = savedInstanceState?.getBoolean("pairRule") == true
        pickingTrack = savedInstanceState?.getString("pickingTrack")
        WindowCompat.setDecorFitsSystemWindows(window, false)
        loadBrowser()
        refreshStudy()
        screen = NativePlayerScreen(this, savedInstanceState)
        setContent { screen.Content() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!screen.back()) {
                    if (externalView) finish() else moveTaskToBack(true)
                }
            }
        })
        subscriptions.add(graph.coordinator.observeListeningRange(playbackType)
            .observeOn(AndroidSchedulers.mainThread()).subscribe { opt ->
                uiModel.update { it.copy(range = opt.value) }
            })
        publishPreferences(); publishPermission(); publishEnvironment()
        if (!externalView) {
        subscriptions.add(player.getPlayerStateObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({
            uiModel.playback(it == PlayerState.PLAY, it == PlayerState.LOADING || it == PlayerState.PREPARING)
            val failed = it is PlayerState.Error
            uiModel.update { state -> state.copy(audioFailed = failed) }
            if (it is PlayerState.Error) error("音频播放失败，请检查文件是否可读取")
        }, {}))
        subscriptions.add(player.getPlaybackSpeedObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ publishPreferences() }, {}))
        subscriptions.add(player.getRepeatModeObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ publishPreferences() }, {}))
        subscriptions.add(player.getRandomPlayingObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ publishPreferences() }, {}))
        subscriptions.add(timer.getSleepTimerCountDownObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ millis ->
            if(millis == -1L && !timer.isEndOfTrack()) preferences.previousRepeat = null
            val setting = when {
                timer.isEndOfTrack() -> SleepSetting(SleepMode.End)
                millis >= 0 -> SleepSetting(SleepMode.Timer, timer.getSleepTimerTime()/60000)
                else -> SleepSetting()
            }
            uiModel.update { it.copy(sleep = setting) }
        }, {}))
        } else {
            val external = graph.externalPlayer
            subscriptions.add(external.getPlaybackSpeedObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ externalSpeed=it; publishPreferences() }, {}))
            subscriptions.add(external.getExternalPlayerRepeatModeObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ externalRepeat=it; publishPreferences() }, {}))
        }
        lifecycleScope.launch { model.state.collect { state ->
            if (externalView) {
                val file = state.track
                val previous = transport.current
                if (file?.uri != previous?.id || file != null && previous?.duration != state.duration) {
                    val entries = if (file == null) emptyList() else listOf(NativeQueueEntry("incoming",
                        AudioTrack(file.uri, file.name, if (folderView) "手选文件夹" else "从文件打开",
                            state.duration, fileName = file.name, parentDocument = file.parentDocument?.toString().orEmpty())))
                    uiModel.queue(entries, "incoming")
                    if (previous?.id != file?.uri) uiModel.position(state.position)
                }
                uiModel.playback(state.playing,state.openingAudio)
            }
            if (lastDocument !== state.document) {
                if (lastDocument != null && lastDocument?.fingerprint != state.document?.fingerprint)
                    graph.coordinator.clearSentencePractice(playbackType)
                lastDocument = state.document
            }
            publishOffset()
            if(state.noticeSequence != lastNotice) { lastNotice = state.noticeSequence; if(state.notice != 0) error(getString(state.notice)) }
        } }
        if (!externalView) { library.start(); refreshVoiceRoots() }
        lifecycleScope.launch {
            try {
                if(withContext(Dispatchers.IO){ LegacyUiPreferences.migrate(this@PlayerV12Activity,store.study) })
                    { refreshStudy(); loadBrowser() }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) { android.util.Log.w("DLSound","Legacy UI preferences import",e);error("旧版界面数据暂时无法迁移。重新打开时会重试。") }
        }
    }

    private fun publishPreferences() {
        val prefs = PlayerPreferences(PlayerTheme.from(store.theme), store.mode, store.furigana, store.fontSize,
            store.rubyScale, store.depthEnabled, preferences.sort,
            if(externalView) externalSpeed else player.getPlaybackSpeed(), PlaybackRepeat.from(if(externalView) externalRepeat else player.getRepeatMode()),
            !externalView && player.isRandomPlayingEnabled(),layoutMode, keepScreenOn = store.keepScreenOn)
        val favorites = preferences.favorites
        uiModel.update { it.copy(prefs = prefs, library = it.library.copy(favorites = favorites)) }
    }
    private fun publishPermission() = uiModel.update { it.copy(environment = it.environment.copy(
        mediaPermission = Permissions.hasFilePermission(this), videoOptional = Build.VERSION.SDK_INT >= 33,
        videoGranted = Build.VERSION.SDK_INT < 33 || Permissions.hasPermission(this,Manifest.permission.READ_MEDIA_VIDEO),
        treeGranted = contentResolver.persistedUriPermissions.any { grant -> grant.isReadPermission && android.provider.DocumentsContract.isTreeUri(grant.uri) }
    )) }
    private fun publishEnvironment() {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        uiModel.update { it.copy(environment = it.environment.copy(appVersion = appInfo.versionName.orEmpty(), buildCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(appInfo).toInt(),
            buildKind = when {
                applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 -> "调试版"
                appInfo.versionName.orEmpty().contains("-astra.") -> "体验版"
                else -> "正式版"
            },
            systemDark = dark, reducedMotion = Settings.Global.getFloat(contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) == 0f)) }
        val theme = store.theme
        val useDark = theme == "dark" || theme == "system" && dark
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !useDark; isAppearanceLightNavigationBars = !useDark }
        window.decorView.setBackgroundColor(Color.parseColor(if(useDark) "#121715" else "#fafbf9"))
    }
    private fun publishOffset() {
        val s = model.state.value; val track = s.track; val doc = s.document
        val controls = SubtitleControls(
            if (track != null && doc != null) store.offsetKey(track.uri,doc.fingerprint) else "",
            if (track != null && doc != null) store.offset(track.uri,doc.fingerprint) else 0,
            track?.let { store.manualUri(it.uri) != null || store.pairBinding("track",it.uri) != null } == true, model.hasPairRule())
        uiModel.update { it.copy(subtitles = controls) }
    }
    internal fun exportBackup() = operation { requireBackupCatalog(); check(!backups.busy); saveBackup.launch("DL-Sound-backup.json") }
    internal fun importBackup() = operation { requireBackupCatalog(); check(!backups.busy); backups.startRestore() }
    internal fun moveWork(old: String, dest: String, done: () -> Unit) = operation(done) {
        check(!backups.busy) { "请等待备份操作完成" }
        graph.backups.moveWork(backupSnapshot(), old, dest)
        refreshStudy()
    }
    internal suspend fun workPosition(ids: List<Long>) = uiModel.workPosition(ids)
    internal suspend fun checkUpdate() = graph.information.latest(appInfo.versionName.orEmpty())
    internal suspend fun readNotice(notice: BundledNotice) = graph.information.readNotice(notice)
    internal fun openRelease() = operation { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(graph.information.releasePage))) }
    internal fun sleep(setting: SleepSetting) = operation {
        timer.stop()
        when(setting.mode) {
            SleepMode.Timer -> { timer.setSleepTimerTime(setting.minutes.coerceIn(1,240)*60000); timer.start() }
            SleepMode.End -> { preferences.previousRepeat = player.getRepeatMode(); timer.stopAtEndOfTrack() }
            SleepMode.Off -> Unit
        }
        uiModel.update { it.copy(sleep = setting) }
    }
    internal fun pickAudioFolder() = audioFolderPicker.launch(preferences.lastAudioTree?.let(Uri::parse))
    internal fun folderUp() = model.up()
    internal fun canSkip(direction: Int) = model.canSkip(direction)
    internal fun folderOpen(file: LearningFile, done: () -> Unit) = operation(done) {
        require(folderView && !learning.browsing && file in learning.files) { "文件已变化，请重新打开目录" }
        model.open(file)
    }
    internal fun equalizer() {
        if(supportFragmentManager.findFragmentByTag("equalizer") == null)
            com.github.anrimian.musicplayer.ui.equalizer.EqualizerDialogFragment().show(supportFragmentManager,"equalizer")
    }
    internal fun requestMedia() = requestAccess(Permissions.getFilePermissionName())
    internal fun requestVideo() = requestAccess(if(Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Permissions.getFilePermissionName())
    internal fun refresh() = operation {
        publishPermission()
        library.refresh()
    }
    internal fun favorite(id: String) {
        preferences.toggleFavorite(state.library.catalog, id)
        publishPreferences()
    }
    private fun operation(onSuccess: (() -> Unit)? = null, block:suspend () -> Unit) {
        lifecycleScope.launch {
            try { block(); onSuccess?.invoke() }
            catch (e:kotlinx.coroutines.CancellationException) { throw e }
            catch (e:Exception) { error(e.localizedMessage ?: "操作未完成，请重试") }
        }
    }

    internal fun togglePlayback() { if(externalView) model.playPause() else player.playOrPause() }
    internal fun ownsSubtitle(id: String) = model.ownsSubtitle(id)
    internal fun seekDialogue(id: String, document: SubtitleDocument, cueId: String): Boolean {
        if (transport.current?.id != id || !model.ownsSubtitle(id) || learning.document !== document) return false
        model.seekCue(document.fingerprint, cueId)
        return true
    }
    internal fun seekTo(ms:Long) { if(externalView) model.seek(ms) else player.onSeekFinished(ms.coerceIn(0,transport.duration.coerceAtLeast(0))) }
    internal fun skipTrack(previous:Boolean) {
        if(folderView) { if(previous) model.previous() else model.next() }
        else { timer.cancelEndOfTrack(); if(previous) player.skipToPrevious() else player.skipToNext() }
    }
    internal fun playTracks(ids:List<Long>,index:Int,position:Long?,onSuccess:()->Unit) = operation(onSuccess) {
        graph.queue.play(ids, index, position, tracks)
        if(Build.VERSION.SDK_INT>=33 && !Permissions.hasPermission(this,Manifest.permission.POST_NOTIFICATIONS))
            mediaPermission.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }
    internal fun jumpTo(itemId: Long) = graph.queue.jumpTo(itemId)
    internal fun appendTrack(id: Long, next: Boolean) = operation {
        graph.queue.append(requireNotNull(tracks[id]) { "音轨已移除" }, next)
    }
    internal fun removeQueueItem(id: Long) = operation {
        library.queue.find { it.itemId == id }?.let { graph.queue.remove(it) }
    }
    internal fun moveQueueItem(id: Long, target: Long) = operation { graph.queue.move(id, target) }
    internal fun clearQueue() = operation { graph.queue.clear() }
    internal fun stopPractice(key: String) = operation {
        graph.coordinator.changeListeningRange(playbackType, key, PracticeRequest.Stop)
    }

    internal fun repeatClip(key: String, start: Long, end: Long, passes: Int) = operation {
        val clip = PracticeRequest.Clip(start, end, transport.duration, passes)
        graph.coordinator.changeListeningRange(playbackType, key, clip)
    }

    internal fun openBookmark(key: String, mark: Bookmark, done: () -> Unit) = operation(done) {
        val track = if (externalView) null else requireNotNull(tracks[key.toLong()]) { "音轨已移除" }
        val clip = PracticeRequest.Clip(mark.start, mark.end, track?.duration ?: transport.duration, pauseAtEnd = true)
        if (track != null && library.current?.id != track.id) graph.queue.openBookmark(track, library.queue)
        graph.coordinator.changeListeningRange(playbackType, key, clip)
    }

    internal fun repeatSentences(key: String, fingerprint: String, passes: Int) = operation {
        val duration = transport.duration
        val document = requireNotNull(learning.document) { "请先加载字幕" }
        val track = requireNotNull(learning.track)
        require(document.fingerprint == fingerprint && ownsSubtitle(key)) { "字幕已变化，请重新打开复听面板" }
        val offset = store.offset(track.uri, fingerprint)
        val position = uiModel.position.value
        val request = withContext(Dispatchers.Default) {
            PracticeRequest.Sentences(document.practiceSentences(position, duration, offset), duration, passes)
        }
        require(learning.document === document && store.offset(track.uri, fingerprint) == offset) {
            "字幕或偏移已变化，请重新开始练习"
        }
        graph.coordinator.changeListeningRange(playbackType, key, request)
    }

    internal fun selectSubtitle()=operation { pickingTrack=requireNotNull(model.state.value.track) { "请先选择音轨" }.uri;subtitlePicker.launch(subtitleTypes) }
    internal fun selectPair() = operation {
        val track = requireNotNull(model.state.value.track) { "请先选择音轨" }.uri
        screen.prompts.confirm(
            "配对日文和中文字幕", "先选日文，再选中文。两份字幕可以使用不同格式和时间轴。",
            "选择日文文件", checkbox = "同目录其他音轨也使用这两个文件名后缀"
        ) { applyRule ->
            pairTrack = track
            pairJa = null
            applyPairRule = applyRule
            japanesePicker.launch(subtitleTypes)
        }
    }
    internal fun automaticSubtitles()=model.automaticSubtitle()
    internal fun clearSubtitleRule()=model.clearPairRule()
    internal fun correctReading(key:String,cue:String="")=operation {
        require(key==state.subtitles.key) { "字幕已变化，请重新选择台词" }
        showCorrection(cue)
    }
    internal fun setSubtitleOffset(key:String,value:Long)=operation {
        val state=model.state.value
        val track=requireNotNull(state.track);val doc=requireNotNull(state.document)
        require(key==store.offsetKey(track.uri,doc.fingerprint)) { "字幕已变化，请重新调整" }
        if(value!=store.offset(track.uri,doc.fingerprint)) graph.coordinator.clearSentencePractice(playbackType)
        store.setOffset(track.uri,doc.fingerprint,value);publishOffset()
    }

    private fun requestAccess(permission: String) {
        if (Permissions.hasPermission(this, permission)) { library.start(); publishPermission(); return }
        if (preferences.previouslyDenied(permission) && !shouldShowRequestPermissionRationale(permission)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",packageName,null)))
        } else {
            mediaPermission.launch(arrayOf(permission))
        }
    }
    internal fun sortOrder(order: LibrarySort) {
        preferences.sort = order
        publishPreferences()
    }
    internal fun theme(value: PlayerTheme) { store.theme=value.id; publishEnvironment(); publishPreferences() }
    internal fun language(value: SubtitleMode) { model.mode(value); publishPreferences() }
    internal fun ruby(value: Boolean) { model.furigana(value); publishPreferences() }
    internal fun font(value: Int) { model.font(value.coerceIn(16,40)-store.fontSize); publishPreferences() }
    internal fun rubyScale(value: Float) { store.rubyScale=value; publishPreferences() }
    internal fun keepScreenOn(value: Boolean) { store.keepScreenOn = value; publishPreferences() }
    internal fun depth(value: Boolean) { store.depthEnabled=value; publishPreferences() }
    internal fun speed(value: Float) {
        if(externalView) graph.externalPlayer.setPlaybackSpeed(value.coerceIn(.5f,2f)) else player.setPlaybackSpeed(value.coerceIn(.5f,2f))
        publishPreferences()
    }
    internal fun repeatMode(value: PlaybackRepeat) { timer.cancelEndOfTrack(); player.setRepeatMode(value.playerMode); publishPreferences() }
    internal fun shuffle(value: Boolean) { player.setRandomPlayingEnabled(value); publishPreferences() }
    internal fun restorePreferences(p: JSONObject) {
        layoutMode.restored(p).takeIf { it!=layoutMode }?.let(::setLayout)
        if(p.has("librarySort")) sortOrder(LibrarySort.from(p.getString("librarySort")))
        if(p.has("theme")) theme(PlayerTheme.from(p.getString("theme")))
        if(p.has("language")) language(SubtitleMode.entries.find { it.languageCode == p.getString("language") } ?: SubtitleMode.JAPANESE)
        if(p.has("ruby")) ruby(p.getBoolean("ruby"))
        if(p.has("font")) font(p.getInt("font"))
        if(p.has("rubyScale")) rubyScale(p.getDouble("rubyScale").toFloat())
        p.restoredKeepScreenOn(store.keepScreenOn).takeIf { it != store.keepScreenOn }?.let(::keepScreenOn)
        if(p.has("depth")) depth(p.getBoolean("depth"))
        if(p.has("speed")) speed(p.getDouble("speed").toFloat())
        if(p.has("repeat")) repeatMode(PlaybackRepeat.entries.find { it.id == p.getString("repeat") } ?: PlaybackRepeat.Off)
        if(p.has("shuffle")) shuffle(p.getBoolean("shuffle"))
    }
    internal fun createPlaylist(name: String, trackId: Long? = null, done: () -> Unit = {}) = operation(done) {
        graph.lists.create(name, trackId?.let { requireNotNull(tracks[it]) { "音轨已移除" } })
    }
    internal fun renamePlaylist(id: Long, name: String) = operation { graph.lists.rename(id, name) }
    internal fun deletePlaylist(id: Long, done: () -> Unit) = operation(done) { graph.lists.delete(id) }
    internal fun addToPlaylist(id: Long, trackId: Long, repeat: Boolean = false) = operation {
        val added = graph.lists.add(id, requireNotNull(tracks[trackId]) { "音轨不存在" }, repeat)
        error(if (added) "已加入歌单" else "这首音轨已在歌单中")
    }
    internal fun removeFromPlaylist(id: Long, entryId: String) = operation { graph.lists.remove(id, entryId) }
    private fun showCorrection(cueId: String) {
        val s=model.state.value; val document=requireNotNull(s.document) { "当前音轨没有可修正的字幕" }
        val trackUri = s.track?.uri ?: return
        val position = uiModel.position.value
        val offset = store.offset(trackUri, document.fingerprint)
        val cue = s.rendered.firstOrNull { rendered ->
            rendered.cue.kind == CueKind.DIALOGUE && if (cueId.isEmpty()) {
                rendered.cue.activeAt(position, s.duration, offset)
            } else rendered.cue.id == cueId
        } ?: run { error("当前位置没有可修正的台词"); return }
        screen.editReading(cue) { index, reading ->
            model.correct(trackUri, document.fingerprint, cue.cue.id, index, reading, cue.pieces[index])
        }
    }

    internal suspend fun artwork(track: AudioTrack, maxSize: Int, root: String, forWork: Boolean) =
        graph.listening.cover(track, maxSize, root, forWork)
    internal fun error(text: String) { if (!isDestroyed) Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }
    override fun onStart() {
        super.onStart()
        val positions = model.playbackPositions
        val visiblePositions = if (externalView) positions else positions.throttleLatest(200, TimeUnit.MILLISECONDS)
            .observeOn(AndroidSchedulers.mainThread())
        positionUpdates = visiblePositions.subscribe({ position ->
            uiModel.position(position)
        }, { error("无法读取播放进度") })
    }

    override fun onStop() {
        positionUpdates?.dispose()
        positionUpdates = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (::screen.isInitialized) { publishPermission(); publishEnvironment(); refreshStudy(); publishPreferences(); if (!externalView && Permissions.hasFilePermission(this)) library.start() }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pairTrack",pairTrack); outState.putString("pairJa",pairJa?.toString())
        outState.putBoolean("pairRule",applyPairRule); outState.putString("pickingTrack",pickingTrack)
        screen.save(outState)
        super.onSaveInstanceState(outState)
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); publishEnvironment() }
    override fun onDestroy() {
        subscriptions.dispose()
        if (libraryBinding.isInitialized()) library.close()
        super.onDestroy()
    }
}
