package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.domain.interactors.player.PlayerType
import com.github.anrimian.musicplayer.data.models.composition.source.ExternalCompositionSource
import com.github.anrimian.musicplayer.domain.models.composition.source.LibraryCompositionSource
import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.widget.doAfterTextChanged
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.data.utils.Permissions
import com.github.anrimian.musicplayer.di.Components
import com.github.anrimian.musicplayer.domain.Constants.PLAY_QUEUE_MAX_ITEMS_COUNT
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.play_queue.PlayQueueItem
import com.github.anrimian.musicplayer.domain.models.player.PlayerState
import com.github.anrimian.musicplayer.ui.learning.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.Disposable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** APK-only presentation. All playback/queue/library/subtitle state remains in Android. */
open class PlayerV12Activity : AppCompatActivity() {
    protected open val externalView = false
    protected open val folderView = false
    protected open val restoreExternal = false
    internal val restoresExternal get() = restoreExternal
    private var externalSpeed = 1f
    private var externalRepeat = 0
    private val component get() = Components.getAppComponent()
    private val player get() = component.libraryPlayerInteractor()
    private val playlistService get() = component.playlistsInteractor()
    private val playbackType get() = if (externalView) PlayerType.EXTERNAL else PlayerType.LIBRARY
    private val timer get() = component.sleepTimerInteractor()
    private val subscriptions = CompositeDisposable()
    private val librarySubscriptions = CompositeDisposable()
    private lateinit var screen: NativePlayerScreen
    private lateinit var model: LearningViewModel
    private lateinit var store: LearningStore
    private val appInfo by lazy { packageManager.getPackageInfo(packageName, 0) }
    private val preferences by lazy { getSharedPreferences("dlsound-player", MODE_PRIVATE) }
    internal val layoutMode get() = LayoutMode.from(preferences.getString("layoutMode",null))
    private var scanJob: kotlinx.coroutines.Job? = null
    private var observingMedia = false
    private val rootsKey = LearningStore.VOICE_ROOTS_KEY
    private fun rootUris() = preferences.getStringSet(rootsKey,emptySet()).orEmpty().toSet()
    private val voicePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            val wasGranted = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            retain(uri)
            val edit = preferences.edit().putStringSet(rootsKey,rootUris()+uri.toString())
            if (!wasGranted) edit.putBoolean("voice-grant/"+uri,true)
            edit.apply()
            refreshVoiceRoots()
        }.onFailure { error("未能保存目录读取权限") }
    }
    internal fun pickVoiceRoot() = voicePicker.launch(null)
    internal fun removeVoiceRoot(uri: String) {
        preferences.edit().putStringSet(rootsKey,rootUris()-uri).apply()
        if (preferences.getBoolean("voice-grant/"+uri,false) && uri != store.treeUri &&
            uri != preferences.getString("lastAudioTree",null)) {
            runCatching { contentResolver.releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            preferences.edit().remove("voice-grant/"+uri).apply()
        }
        refreshVoiceRoots()
    }
    internal fun refreshVoiceRoots() {
        if (externalView) return
        scanJob?.cancel()
        val roots = rootUris().sorted().map { uri ->
            state.library.roots.entries.find { it.uri == uri } ?: VoiceRoot(uri,
                runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(uri)) }
                    .getOrDefault(uri).substringAfterLast('/').substringAfterLast(':'))
        }
        uiModel.library { it.copy(roots=VoiceRoots(roots,true)) }
        scanJob = lifecycleScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    val dao=component.compositionsDao()
                    VoiceRootScanner(applicationContext,dao).scan(roots).also { VoiceProgress(dao,store.folderPositions).restore() }
                }
                uiModel.library { it.copy(roots=VoiceRoots(entries), artworkRevision=it.artworkRevision+1) }
                model.refreshLibraryFile()
                publishPermission()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                uiModel.library { it.copy(roots=VoiceRoots(roots)) }
                error("音声目录扫描失败，请重试")
            }
        }
    }
    internal fun setLayout(mode: LayoutMode) {
        preferences.edit().putString("layoutMode",mode.id).apply()
        publishPreferences()
        screen.layoutChanged(mode)
    }
    internal val uiModel: PlayerViewModel by viewModels()
    private val state get() = uiModel.state.value
    private val transport get() = uiModel.transport.value
    private val librarySource = PlayerLibrarySource()
    private var tracks: Map<Long, Composition> = emptyMap()
    internal fun backupRows() = state.library.catalog.tracks.associate { it.id.toLong() to it.backupMetadata() }
    private var queue = emptyList<PlayQueueItem>()
    private var currentItem: Long? = null
    private var positionUpdates: Disposable? = null
    internal val learning get() = model.state.value
    internal val learningFlow get() = model.state
    internal val isExternal get() = externalView
    internal val isFolderPlayer get() = folderView
    private fun loadBrowser() {
        val saved = JSONObject(preferences.getString("folderBrowser", "{}") ?: "{}")
        uiModel.library { it.copy(browser = BrowserLocation(saved.optBoolean("tree"), saved.text("path"))) }
    }
    internal fun saveBrowser(tree: Boolean, path: String) {
        preferences.edit().putString("folderBrowser", json("tree" to tree, "path" to path).toString()).apply()
        uiModel.library { it.copy(browser = BrowserLocation(tree, path)) }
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
    private var started = false
    private var pickingTrack: String? = null
    private var lastDocument: SubtitleDocument? = null
    private var lastNotice = 0

    private val mediaPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        grants.forEach { (permission,granted) -> preferences.edit().putBoolean("asked-"+permission,!granted).apply() }
        publishPermission(); if (!externalView && Permissions.hasFilePermission(this)) { startLibrary() }
    }
    internal val backups: PlayerBackupFlow by lazy { PlayerBackupFlow(this,store,preferences,screen) {
        openBackup.launch(arrayOf("application/json","text/plain","application/octet-stream"))
    } }
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> backups.exportTo(uri) }
    internal fun requireBackupCatalog() {
        check((Permissions.hasFilePermission(this) || state.library.roots.entries.any { it.error.isEmpty() }) && !state.library.roots.scanning && started && !state.library.loading
                && state.library.error.isEmpty()) { "请先授权并等候曲库成功加载" }
    }
    internal fun libraryBackup() = LibraryBackup(store,backupRows(),tracks,state.library.catalog.aliases)
    internal suspend fun liveBackupPosition(): com.github.anrimian.musicplayer.data.database.entities.play_queue.FilePositionEntity? {
            val activeId = queue.find { it.itemId == currentItem }?.id
            return if (activeId != null && transport.playing &&
                component.playerCoordinator().isPlayingLibrarySource(activeId)) {
                val ms = player.getTrackPosition().await()
                if (ms >= 0 && component.playerCoordinator().isPlayingLibrarySource(activeId))
                    com.github.anrimian.musicplayer.data.database.entities.play_queue.FilePositionEntity(activeId, ms, System.currentTimeMillis())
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
            preferences.edit().putString("lastAudioTree", uri.toString()).apply()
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
            MaterialAlertDialogBuilder(dialogContext()).setTitle("选择中文字幕")
                .setMessage("日文字幕已选好。接下来选择对应的中文文件。")
                .setPositiveButton("选择中文文件") { _,_ -> chinesePicker.launch(subtitleTypes) }
                .setNegativeButton("取消",null).show()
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
        store = LearningStore(this)
        if (!timer.isEndOfTrack() && preferences.contains("sleep-previous-repeat")) {
            if (player.getRepeatMode()==3) player.setRepeatMode(preferences.getInt("sleep-previous-repeat",0))
            preferences.edit().remove("sleep-previous-repeat").apply()
        }
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST") return LearningViewModel(application, !externalView, externalView && !folderView && !restoreExternal, folderView && !restoreExternal) as T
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
        subscriptions.add(component.playerCoordinator().observeListeningRange(playbackType)
            .observeOn(AndroidSchedulers.mainThread()).subscribe { opt ->
                uiModel.update { it.copy(range = opt.value) }
            })
        publishPreferences(); publishPermission(); publishEnvironment()
        if (!externalView) {
        subscriptions.add(player.getPlayQueueObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ queue = it; publishQueue() }, { error("播放队列读取失败") }))
        subscriptions.add(player.getCurrentQueueItemObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ currentItem = it.playQueueItem?.itemId; selectQueueItem() }, {}))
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
            if(millis == -1L && !timer.isEndOfTrack()) preferences.edit().remove("sleep-previous-repeat").apply()
            val setting = when {
                timer.isEndOfTrack() -> SleepSetting(SleepMode.End)
                millis >= 0 -> SleepSetting(SleepMode.Timer, timer.getSleepTimerTime()/60000)
                else -> SleepSetting()
            }
            uiModel.update { it.copy(sleep = setting) }
        }, {}))
        } else {
            val external = component.learningPlayerInteractor()
            subscriptions.add(external.getPlaybackSpeedObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ externalSpeed=it; publishPreferences() }, {}))
            subscriptions.add(external.getExternalPlayerRepeatModeObservable().observeOn(AndroidSchedulers.mainThread()).subscribe({ externalRepeat=it; publishPreferences() }, {}))
        }
        lifecycleScope.launch { model.state.collect { state ->
            if (externalView) {
                val file = state.track
                val previous = transport.current
                if (file?.uri != previous?.id || file != null && previous?.duration != state.duration) {
                    val entries = if (file == null) emptyList() else listOf(NativeQueueEntry("incoming",
                        NativeAudio(file.uri, file.name, if (folderView) "手选文件夹" else "从文件打开",
                            state.duration, fileName = file.name, parentDocument = file.parentDocument?.toString().orEmpty())))
                    uiModel.queue(entries, "incoming")
                    if (previous?.id != file?.uri) uiModel.position(state.position)
                }
                uiModel.playback(state.playing,state.openingAudio)
            }
            if (lastDocument !== state.document) {
                if (lastDocument != null && lastDocument?.fingerprint != state.document?.fingerprint)
                    component.playerCoordinator().clearSentencePractice(playbackType)
                lastDocument = state.document
            }
            publishOffset()
            if(state.noticeSequence != lastNotice) { lastNotice = state.noticeSequence; if(state.notice != 0) error(getString(state.notice)) }
        } }
        if (!externalView) { startLibrary(); refreshVoiceRoots() }
        lifecycleScope.launch {
            try {
                if(withContext(Dispatchers.IO){ LegacyUiPreferences.migrate(this@PlayerV12Activity,store.study) })
                    { refreshStudy(); loadBrowser() }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) { android.util.Log.w("DLSound","Legacy UI preferences import",e);error("旧版界面数据暂时无法迁移。重新打开时会重试。") }
        }
    }

    private fun startLibrary(triggerScan: Boolean = true) {
        if (externalView) return
        if (Permissions.hasFilePermission(this) && !observingMedia) {
            observingMedia = true
            component.storageScannerInteractor().runStorageObserver()
            if (triggerScan) component.storageScannerInteractor().rescanStorage()
        }
        if (started) return
        started = true
        uiModel.library { it.copy(loading = true, error = "") }
        component.musicServiceInteractor().prepare()
        librarySubscriptions.add(librarySource.catalogs { Permissions.hasFilePermission(this) }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ library ->
                tracks = library.compositions
                uiModel.library { it.copy(catalog = library.catalog, loading = false, error = "") }
                publishQueue()
            }, {
                uiModel.library { it.copy(loading = false, error = "音乐库读取失败，请重新授权或刷新") }
            }))
        librarySubscriptions.add(librarySource.playlists()
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ playlists ->
                uiModel.library { it.copy(playlists = playlists) }
            }, { error("歌单读取失败") }))
    }
    private fun publishQueue() = uiModel.queue(queue.map {
        NativeQueueEntry(it.itemId.toString(), state.library.catalog.byId[it.id.toString()] ?: it.toPlayerAudio())
    }, currentItem?.toString())
    private fun selectQueueItem() = uiModel.select(currentItem?.toString())
    private fun publishPreferences() {
        val prefs = PlayerPreferences(PlayerTheme.from(store.theme), store.mode, store.furigana, store.fontSize,
            store.rubyScale, store.depthEnabled, LibrarySort.from(preferences.getString("librarySort","default")),
            if(externalView) externalSpeed else player.getPlaybackSpeed(), PlaybackRepeat.from(if(externalView) externalRepeat else player.getRepeatMode()),
            !externalView && player.isRandomPlayingEnabled(),layoutMode, keepScreenOn = store.keepScreenOn)
        val favorites = preferences.getStringSet("favorites",emptySet()).orEmpty().toSet()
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
            buildKind = if(applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) "调试版" else "正式版",
            systemDark = dark, reducedMotion = Settings.Global.getFloat(contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) == 0f)) }
        val theme = store.theme
        val useDark = theme == "dark" || theme == "system" && dark
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !useDark; isAppearanceLightNavigationBars = !useDark }
        window.decorView.setBackgroundColor(Color.parseColor(if(useDark) "#151719" else "#ffffff"))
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
        val rows = backupRows()
        withContext(Dispatchers.IO) {
            check(store.study.move(old,dest))
            LibraryProgress(store,component.compositionsDao(),rows).restore(emptyList())
        }
        refreshStudy()
    }
    internal suspend fun workPosition(ids: List<Long>): WorkPosition? {
        val aliases=state.library.catalog.aliases
        val selected=ids.toSet()
        val all=ids+aliases.filterValues {it in selected}.keys
        val saved = withContext(Dispatchers.IO) { all.chunked(400).mapNotNull(component.compositionsDao()::latestHeard).maxByOrNull { it.lastHeard } }
        val active = queue.find { it.itemId == currentItem }?.id?.let { aliases[it] ?: it }
        return if(active != null && active in ids && transport.playing) WorkPosition(active.toString(), uiModel.position.value)
            else saved?.let { WorkPosition((aliases[it.audioId] ?: it.audioId).toString(),it.trackPosition) }
    }
    internal suspend fun checkUpdate() = withContext(Dispatchers.IO) { ReleaseChannel.check(appInfo.versionName.orEmpty()) }
    internal fun openRelease() = operation { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(ReleaseChannel.page))) }
    internal fun sleep(setting: SleepSetting) = operation {
        timer.stop()
        when(setting.mode) {
            SleepMode.Timer -> { timer.setSleepTimerTime(setting.minutes.coerceIn(1,240)*60000); timer.start() }
            SleepMode.End -> { preferences.edit().putInt("sleep-previous-repeat",player.getRepeatMode()).apply(); timer.stopAtEndOfTrack() }
            SleepMode.Off -> Unit
        }
        uiModel.update { it.copy(sleep = setting) }
    }
    internal fun pickAudioFolder() = audioFolderPicker.launch(preferences.getString("lastAudioTree",null)?.let(Uri::parse))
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
    private var refreshing = false
    internal fun refresh() {
        if(refreshing) return
        refreshing = true
        operation {
            try {
                publishPermission()
                val hasMedia = Permissions.hasFilePermission(this@PlayerV12Activity)
                val hasRoots = rootUris().isNotEmpty()
                check(hasMedia || hasRoots) { "请先添加音声根目录或允许访问音乐库" }
                if (hasMedia) {
                    librarySubscriptions.clear()
                    started = false
                    startLibrary(triggerScan = false)
                    component.storageScannerInteractor().runRescanStorage().timeout(30, TimeUnit.SECONDS).await()
                }
                if (hasRoots) {
                    refreshVoiceRoots()
                    scanJob?.join()
                }
                error("刷新完成")
            } catch(e: java.util.concurrent.TimeoutException) { throw IllegalStateException("刷新超时，请重试",e) }
            finally { refreshing = false }
        }
    }
    internal fun favorite(id: String) {
        val values = preferences.getStringSet("favorites",emptySet()).orEmpty().toMutableSet()
        if (!values.add(id)) values.remove(id)
        preferences.edit().putStringSet("favorites",values).apply()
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
        require(ids.isNotEmpty() && index in ids.indices && ids.size<=PLAY_QUEUE_MAX_ITEMS_COUNT && ids.all(tracks::containsKey)) { "音轨不可用或队列过长，请刷新音乐库" }
        timer.cancelEndOfTrack()
        player.setQueueAndPlay(ids,index).await()
        if(position!=null) {
            component.playerCoordinator().waitForLibrarySource(ids[index]).timeout(8,TimeUnit.SECONDS).observeOn(AndroidSchedulers.mainThread()).await()
            player.onSeekFinished(position.coerceIn(0,tracks.getValue(ids[index]).duration.coerceAtLeast(0)))
        }
        if(Build.VERSION.SDK_INT>=33 && !Permissions.hasPermission(this,Manifest.permission.POST_NOTIFICATIONS))
            mediaPermission.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }
    internal fun jumpTo(itemId:Long){ timer.cancelEndOfTrack();player.skipToItem(itemId) }
    internal fun appendTrack(id:Long,next:Boolean) = operation {
        val track=requireNotNull(tracks[id]) { "音轨已移除" }
        if(next) player.addCompositionsToPlayNext(listOf(track)).await() else player.addCompositionsToEnd(listOf(track)).await()
    }
    internal fun removeQueueItem(id: Long) = operation {
        val item = queue.find { it.itemId == id } ?: return@operation
        player.removeQueueItem(item).await()
    }
    internal fun moveQueueItem(id:Long,target:Long)=operation { player.moveItem(id,target).await() }
    internal fun clearQueue()=operation { timer.cancelEndOfTrack();player.clearPlayQueue().await() }
    internal fun practice(key:String,start:Long?=null,end:Long?=null,passes:Int=1,open:Boolean=false,pauseAtEnd:Boolean=false,
                          fingerprint:String?=null,onSuccess:(()->Unit)?=null)=operation(onSuccess) {
            val target = if (!externalView) key.toLongOrNull()?.let(tracks::get) else null
            val duration = target?.duration ?: transport.duration
            require(start == null || (start in 0 until duration && (end == null || end in (start+1)..duration))) { "请检查复听的起止时间" }
            if (open && !externalView && target != null &&
                queue.find { it.itemId == currentItem }?.id != target.id) {
                val existing = queue.firstOrNull { it.id == target.id }
                val item = existing ?: run {
                    player.addCompositionsToEnd(listOf(target)).await()
                    player.getPlayQueueObservable()
                        .filter { items -> items.any { it.id == target.id } }
                        .firstOrError().timeout(8, TimeUnit.SECONDS).await()
                        .first { it.id == target.id }
                }
                player.skipToItem(item.itemId)
                // The queue notification can arrive before its audio source is attached.
                component.playerCoordinator().waitForLibrarySource(target.id)
                    .timeout(8, TimeUnit.SECONDS)
                    .observeOn(AndroidSchedulers.mainThread()).await()
                player.play()
            }
            val sentences = if (fingerprint != null) {
                val state = model.state.value
                val document = requireNotNull(state.document) { "请先加载字幕" }
                val track = requireNotNull(state.track)
                require(document.fingerprint == fingerprint) { "字幕已变化，请重新打开复听面板" }
                val offset = store.offset(track.uri, document.fingerprint)
                val position = uiModel.position.value
                val bounds = withContext(Dispatchers.Default) { document.practiceSentences(position, duration, offset) }
                require(model.state.value.document === document && store.offset(track.uri, document.fingerprint) == offset) {
                    "字幕或偏移已变化，请重新开始练习"
                }
                require(bounds.isNotEmpty()) { "当前位置之后没有可练习的台词" }
                bounds
            } else null
            component.playerCoordinator().changeListeningRange(playbackType, { source ->
                when (source) {
                    is ExternalCompositionSource -> source.uri.toString() == key
                    is LibraryCompositionSource -> source.composition.id.toString() == key
                    else -> false
                }
            }, start, end, passes, pauseAtEnd, sentences)
    }
    internal fun selectSubtitle()=operation { pickingTrack=requireNotNull(model.state.value.track) { "请先选择音轨" }.uri;subtitlePicker.launch(subtitleTypes) }
    internal fun selectPair()=operation {
            pairTrack = requireNotNull(model.state.value.track) { "请先选择音轨" }.uri
            pairJa = null
            val checkBox = android.widget.CheckBox(dialogContext()).apply { text = "同目录其他音轨也使用这两个文件名后缀" }
            MaterialAlertDialogBuilder(dialogContext()).setTitle("分别选择日文和中文字幕")
                .setMessage("先选日文，再选中文。两份字幕可以使用不同格式和时间轴。")
                .setView(checkBox).setNegativeButton("取消",null)
                .setPositiveButton("选择日文文件") { _,_ -> applyPairRule=checkBox.isChecked; japanesePicker.launch(subtitleTypes) }.show()
    }
    internal fun automaticSubtitles()=model.automaticSubtitle()
    internal fun clearSubtitleRule()=model.clearPairRule()
    internal fun correctReading(key:String,cue:String="")=operation {
        require(key==state.subtitles.key) { "字幕已变化，请重新选择台词" }
        showCorrection(cue,-1)
    }
    internal fun setSubtitleOffset(key:String,value:Long)=operation {
        val state=model.state.value
        val track=requireNotNull(state.track);val doc=requireNotNull(state.document)
        require(key==store.offsetKey(track.uri,doc.fingerprint)) { "字幕已变化，请重新调整" }
        if(value!=store.offset(track.uri,doc.fingerprint)) component.playerCoordinator().clearSentencePractice(playbackType)
        store.setOffset(track.uri,doc.fingerprint,value);publishOffset()
    }

    private fun requestAccess(permission: String) {
        if (Permissions.hasPermission(this, permission)) { startLibrary(); publishPermission(); return }
        if (preferences.getBoolean("asked-"+permission,false) && !shouldShowRequestPermissionRationale(permission)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",packageName,null)))
        } else {
            mediaPermission.launch(arrayOf(permission))
        }
    }
    internal fun sortOrder(order: LibrarySort) {
        preferences.edit().putString("librarySort",order.id).apply()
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
        if(externalView) component.learningPlayerInteractor().setPlaybackSpeed(value.coerceIn(.5f,2f)) else player.setPlaybackSpeed(value.coerceIn(.5f,2f))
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
    internal fun createPlaylist(name: String, done: () -> Unit = {}) = operation(done) { playlistService.createPlaylist(name).await() }
    internal fun renamePlaylist(id: Long, name: String) = operation { playlistService.updatePlaylistName(id,name) }
    internal fun deletePlaylist(id: Long, done: () -> Unit) = operation(done) { playlistService.deletePlaylist(id) }
    internal fun addToPlaylist(id: Long, trackId: Long) = operation {
        val playlist = playlistService.getPlaylistsObservable().firstOrError().await().first { it.id == id }
        val track = requireNotNull(tracks[trackId]) { "音轨不存在" }
        playlistService.addCompositionsToPlaylist(listOf(track),playlist,false,true).await()
    }
    internal fun removeFromPlaylist(id: Long, entryId: String) = operation {
        val entry = playlistService.getCompositionsObservable(id,null).firstOrError().await().singleOrNull { it.entryId.toString() == entryId }
            ?: throw IllegalArgumentException("歌单条目已变化，请重新选择")
        playlistService.deleteItemFromPlaylist(entry,id).await()
    }
    private fun showCorrection(cueId: String, index: Int) {
        val s=model.state.value; val document=requireNotNull(s.document) { "当前音轨没有可修正的字幕" }
        val trackUri = s.track?.uri ?: return
        val position = uiModel.position.value - store.offset(trackUri, document.fingerprint)
        val cue = s.rendered.firstOrNull { rendered ->
            rendered.cue.kind == CueKind.DIALOGUE && if (cueId.isEmpty()) {
                rendered.cue.activeAt(position, s.duration)
            } else rendered.cue.id == cueId
        } ?: run { error("当前位置没有可修正的台词"); return }
        val candidates=cue.pieces.withIndex().filter { containsKanji(it.value.text) }
        if(candidates.isEmpty()) { error("当前句没有可修正的汉字词语"); return }
        fun edit(i: Int) {
            val piece=cue.pieces[i]
            val field=AppCompatEditText(dialogContext()).apply { setText(piece.reading.orEmpty()); hint="平假名读音"; setSingleLine() }
            val dialog=MaterialAlertDialogBuilder(dialogContext()).setTitle("修正「${piece.text}」读音").setView(field)
                .setPositiveButton("保存",null).setNegativeButton("取消",null)
                .setNeutralButton("恢复原读音") { _,_ -> model.correct(trackUri, document.fingerprint,cue.cue.id,i,null,piece) }.create()
            dialog.setOnShowListener {
                val save = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                save.isEnabled = validReading(field.text.toString().trim())
                field.doAfterTextChanged { text ->
                    val value = text.toString().trim()
                    save.isEnabled = validReading(value)
                    field.error = if (value.isNotEmpty() && !save.isEnabled) "请输入有效的平假名读音" else null
                }
                save.setOnClickListener {
                    model.correct(trackUri, document.fingerprint, cue.cue.id, i, field.text.toString().trim(), piece)
                    dialog.dismiss()
                }
            }
            dialog.show()
        }
        if(index in cue.pieces.indices && containsKanji(cue.pieces[index].text)) edit(index)
        else MaterialAlertDialogBuilder(dialogContext()).setTitle("选择要修正的词语").setItems(candidates.map { "${it.value.text}  ${it.value.reading.orEmpty()}" }.toTypedArray()) { _,which -> edit(candidates[which].index) }.setNegativeButton("取消",null).show()
    }
    internal fun dialogContext(): android.content.Context {
        val config = Configuration(resources.configuration)
        when(store.theme) {
            "dark" -> config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            "light" -> config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        }
        return androidx.appcompat.view.ContextThemeWrapper(this, R.style.HimitsuTheme).apply {
            applyOverrideConfiguration(config)
        }
    }
    private val artworkIo = Dispatchers.IO.limitedParallelism(2)
    internal suspend fun artwork(track: NativeAudio, maxSize: Int, root: String, forWork: Boolean): Bitmap? = withContext(artworkIo) {
        val local = LocalArtwork(this@PlayerV12Activity).find(track,root,forWork,maxSize)
        if (local != null) return@withContext local
        runCatching {
            val uri = track.id.toLongOrNull()?.let { id ->
                val source = component.storageSourceRepository().getStorageSource(id).blockingGet()
                component.contentSourceHelper().createUri(requireNotNull(source))
            } ?: Uri.parse(track.id)
            val retriever = MediaMetadataRetriever()
            val bytes = try { retriever.setDataSource(this@PlayerV12Activity, uri); retriever.embeddedPicture } finally { retriever.release() }
            if (bytes == null || bytes.size > 8 * 1024 * 1024) return@runCatching null
            LocalArtwork.decode(maxSize) { bytes.inputStream() }
        }.getOrNull()
    }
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
        if (::screen.isInitialized) { publishPermission(); publishEnvironment(); refreshStudy(); publishPreferences(); if (Permissions.hasFilePermission(this)) startLibrary() }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pairTrack",pairTrack); outState.putString("pairJa",pairJa?.toString())
        outState.putBoolean("pairRule",applyPairRule); outState.putString("pickingTrack",pickingTrack)
        screen.save(outState)
        super.onSaveInstanceState(outState)
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); publishEnvironment() }
    override fun onDestroy() {
        subscriptions.clear(); librarySubscriptions.clear()
        super.onDestroy()
    }
}
