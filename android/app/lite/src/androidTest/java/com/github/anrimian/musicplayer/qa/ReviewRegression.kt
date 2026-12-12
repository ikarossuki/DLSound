@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.github.anrimian.musicplayer.qa

import android.app.Application
import android.app.Instrumentation
import android.content.ContentUris
import android.net.Uri
import android.os.FileObserver
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.github.anrimian.musicplayer.core.library.BrowserLocation
import com.github.anrimian.musicplayer.core.subtitles.LrcDecoder
import com.github.anrimian.musicplayer.core.subtitles.textFingerprint
import com.github.anrimian.musicplayer.data.listening.LearningStore
import com.github.anrimian.musicplayer.data.listening.LibraryBackup
import com.github.anrimian.musicplayer.data.listening.PlayerSettingsStore
import com.github.anrimian.musicplayer.data.listening.SafLearningFiles
import com.github.anrimian.musicplayer.di.listening.ListeningGraph
import com.github.anrimian.musicplayer.ui.learning.LearningViewModel
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/** Runs inside the debug app on the dedicated phone AVD with the DLSoundMatrix audio fixtures. */
object ReviewRegression {
    @JvmStatic fun run(test: Instrumentation): String {
        val context = test.targetContext
        val store = LearningStore(context)
        val component = com.github.anrimian.musicplayer.di.Components.getAppComponent()
        val output = StringBuilder()
        fun passed(name: String) { output.appendLine("PASS $name"); android.util.Log.i("DLReview", name) }
        // Keep the real Android volume list and vary only its query cursor.
        var readable = false
        val provider = object : android.content.ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: android.content.ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
            override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, args: Array<out String>?) = 0
            override fun query(uri: Uri, columns: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) =
                if (readable) android.database.MatrixCursor(columns) else null
        }
        provider.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "media" })
        val resolver = android.content.ContentResolver.wrap(provider)
        val volumeContext = object : android.content.ContextWrapper(context) {
            override fun getContentResolver() = resolver
        }
        val catalog = com.github.anrimian.musicplayer.data.storage.providers.music.SystemAudioCatalogProvider(volumeContext, component.analytics())
        check(catalog.getAudioFiles(0, true, emptySet()) == null)
        readable = true
        check(catalog.getAudioFiles(0, true, emptySet())?.isEmpty() == true)
        passed("02 Android volume query distinguishes unavailable cursor from successful empty result")
        val origin = UUID.randomUUID().toString()
        val track = "review://$origin"
        val malformed = JSONArray().put(JSONArray().put(origin))
        val records = JSONObject().put(origin, JSONObject())
        check(runCatching { store.validateOrigins(records, malformed) }.isFailure)
        val imported = context.getSharedPreferences("dlsound-imported-readings", 0)
        val key = "origins-" + textFingerprint(track)
        imported.edit().putString(key, malformed.toString()).commit()
        try {
            check(LearningStore(context).offset(track, "doc") == 0L)
            check(store.backupOrigins(track).length() == 1)
        } finally { imported.edit().remove(key).commit() }
        passed("03 malformed incoming and persisted aliases")

        val backup = LibraryBackup(store, emptyMap(), emptyMap(), component.compositionsDao(), component.playlistsInteractor(), component.storageSourceRepository(), component.contentSourceHelper())
        runBlocking {
            val doc = backup.export(JSONObject().put("theme", "invalid"), emptySet())
            val listName = "review-$origin"
            doc.put("playlists", JSONArray().put(JSONObject().put("name", listName).put("members", JSONArray())))
            check(runCatching { backup.restore(doc) }.isFailure)
            val lists = backup.export(JSONObject(), emptySet()).getJSONArray("playlists")
            check((0 until lists.length()).none { lists.getJSONObject(it).getString("name") == listName })
        }
        passed("04 invalid late preference leaves playlists untouched")
        val prefs = context.getSharedPreferences("review-$origin", 0)
        try {
            prefs.edit().putStringSet("favorites", setOf("removed")).commit()
            val settings = PlayerSettingsStore(prefs)
            settings.browser = BrowserLocation(true, "/music/1")
            prefs.edit().putStringSet("favorites", setOf("new")).commit()
            settings.restoreLibrary(setOf("imported"), null)
            check(settings.favorites == setOf("new", "imported"))
            check(settings.browser == BrowserLocation(true, "/music/1"))
            settings.restoreLibrary(emptySet(), false)
            check(settings.browser == BrowserLocation(false, ""))
            prefs.edit().putString("folderBrowser", "{").commit()
            check(settings.browser == BrowserLocation())
            settings.previousRepeat = 1
            check(settings.previousRepeat == 1)
            settings.previousRepeat = null
            check(settings.previousRepeat == null)
            settings.recordPermissions(mapOf("audio" to false, "video" to true))
            check(settings.previouslyDenied("audio") && !settings.previouslyDenied("video"))
        } finally { context.deleteSharedPreferences("review-$origin") }
        passed("05 merge uses live favorites")

        ReviewStorage(context).use { verifySubtitleImport(test, it, ::passed) }
        passed("isolated subtitle bindings and cache removed")
        runBlocking {
            val songs = component.libraryRepository().getAllCompositionsObservable(null).firstOrError().blockingGet()
                .filter { it.title.startsWith("DLMatrix-") }.distinctBy { it.id }.take(2)
            check(songs.size == 2)
            val playlists = component.playlistsInteractor()
            val name = "QA-review-" + origin
            val list = playlists.createPlaylist(name).blockingGet()
            try {
                val expected = listOf(songs[0], songs[1], songs[0])
                val added = playlists.addCompositionsToPlaylist(expected, list, false, false).blockingGet()
                check(added.map { it.id } == expected.map { it.id })
                val stored = playlists.getCompositionsObservable(list.id, null).firstOrError().blockingGet()
                check(stored.map { it.id } == expected.map { it.id })
                check(stored.map { it.entryId }.distinct().size == expected.size)
                passed("playlist keeps A-B-A order and independent entries")
            } finally {
                playlists.deletePlaylist(list.id)
            }
            check(playlists.getPlaylistsObservable().firstOrError().blockingGet().none { it.id == list.id })
            passed("temporary review playlist removed")
        }
        val max = 9_007_199_254_740_991L
        check(LrcDecoder.decode("[offset:-$max]\n[00:00.000]人").cues.single().startMs == max)
        check(LrcDecoder.decode("[offset:-$max]\n[00:00.001]人").cues.isEmpty())
        passed("19 offset safe-integer boundary")
        return output.toString()
    }

    private fun verifySubtitleImport(test: Instrumentation, context: ReviewStorage, passed: (String) -> Unit) {
        val store = LearningStore(context)
        val file = File.createTempFile("review-", ".lrc", context.filesDir)
        val source = Uri.fromFile(file)
        val models = ViewModelStore()
        lateinit var model: LearningViewModel
        test.runOnMainSync {
            val graph = ListeningGraph(context.applicationContext as Application)
            model = ViewModelProvider(models, object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return LearningViewModel(store, SafLearningFiles(context), graph.listening::subtitleSource,
                        graph.externalPlayer, graph.player, libraryMode = false, incoming = true, folderSession = false) as T
                }
            })[LearningViewModel::class.java]
        }
        val closes = AtomicInteger()
        val observer = object : FileObserver(file.path, CLOSE_NOWRITE) {
            override fun onEvent(event: Int, path: String?) { closes.incrementAndGet() }
        }
        fun awaitState(predicate: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + 45000
            while (!predicate() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
            check(predicate()) { "Timed out at track " + model.state.value.track?.uri + ", rendered=" + model.state.value.rendered.size }
        }
        fun open(name: String): String {
            val tracks = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val path = "/storage/emulated/0/Music/DLSoundMatrix/$name"
            val id = context.contentResolver.query(tracks, arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.DATA} = ?", arrayOf(path), null)?.use {
                if (it.moveToFirst()) it.getLong(0) else null
            } ?: error("Missing indexed QA audio: $path")
            val uri = ContentUris.withAppendedId(tracks, id)
            test.runOnMainSync { model.openIncoming(uri) }
            awaitState { model.state.value.track?.uri == uri.toString() && !model.state.value.openingAudio }
            return uri.toString()
        }
        try {
            file.writeText((0 until 1600).joinToString("\n") { "[${it}:00.000]{山|やま}｜山" })
            observer.startWatching()
            val a = open("DLMatrix-mp3-vtt.mp3")
            test.runOnMainSync { model.selectSubtitle(source, a) }
            awaitState { model.state.value.rendered.size == 1600 && store.manualUri(a) == source.toString() }
            val first = model.state.value
            val cue = first.rendered.first()
            check(cue.pieces.first().reading == "やま")
            check(closes.get() == 1) { "Manual import closed source ${closes.get()} times" }
            passed("08 and 10 render 1600 Ruby cues and read manual source once")
            val b = open("DLMatrix-wav-vtt.wav")
            test.runOnMainSync { model.selectSubtitle(source, b) }
            awaitState { model.state.value.rendered.size == 1600 && store.manualUri(b) == source.toString() }
            val doc = requireNotNull(first.document)
            val piece = cue.pieces.first()
            test.runOnMainSync { model.correct(a, doc.fingerprint, cue.cue.id, 0, "かわ", piece) }
            check(store.correctionsFor(b, doc)(cue.cue, piece) != "かわ")
            passed("07 stale correction refused on second track with identical subtitles")
        } finally {
            observer.stopWatching()
            test.runOnMainSync { models.clear() }
        }
    }
}
