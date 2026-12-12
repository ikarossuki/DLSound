package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.net.Uri
import com.github.anrimian.musicplayer.core.library.LibraryCatalog
import com.github.anrimian.musicplayer.core.library.WorkPosition
import com.github.anrimian.musicplayer.core.subtitles.textFingerprint
import com.github.anrimian.musicplayer.data.database.dao.compositions.CompositionsDao
import com.github.anrimian.musicplayer.data.database.entities.play_queue.FilePositionEntity
import com.github.anrimian.musicplayer.data.storage.source.ContentSourceHelper
import com.github.anrimian.musicplayer.domain.interactors.playlists.PlaylistsInteractor
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.repositories.StorageSourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Keep matching decisions and the document they belong to together across screen changes. */
class RestoreSession internal constructor(
    internal val key: String,
    internal val doc: JSONObject,
    val matches: BackupMatches
)

class BackupSnapshot(val catalog: LibraryCatalog, val tracks: Map<Long, Composition>) {
    // Potentially thousands of records. Force the conversion only on the I/O dispatcher.
    internal val rows by lazy { catalog.tracks.associate { it.id.toLong() to it.backupMetadata() } }
}

data class RestoreReport(
    val preferences: JSONObject?,
    val deferredLists: List<String>,
    val lostWorks: List<String>,
    val pendingProgress: Int,
    val partial: Boolean
)

/** Owns document I/O and the resumable draft. No activity, picker, dialog or navigation dependencies. */
class BackupRepository(
    context: Context,
    private val store: LearningStore,
    private val dao: CompositionsDao,
    private val playlists: PlaylistsInteractor,
    private val sources: StorageSourceRepository,
    private val content: ContentSourceHelper,
    private val settings: PlayerSettingsStore
) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val draft = RestoreDraft(app)
    val hasDraft get() = draft.exists

    private fun BackupSnapshot.backup() =
        LibraryBackup(store, rows, tracks, dao, playlists, sources, content, catalog.aliases)

    suspend fun moveWork(library: BackupSnapshot, old: String, dest: String) = withContext(Dispatchers.IO) {
        check(store.study.move(old, dest))
        LibraryProgress(store, dao, library.rows, library.catalog.aliases).restore(emptyList())
    }

    suspend fun export(uri: Uri, library: BackupSnapshot, prefs: JSONObject, position: WorkPosition?) =
        withContext(Dispatchers.IO) {
            val favorites = settings.favorites
            val live = position?.let { FilePositionEntity(it.id.toLong(), it.ms, System.currentTimeMillis()) }
            val bytes = library.backup().export(prefs, favorites, live).toString().toByteArray()
            require(bytes.size <= SafLearningFiles.MAX_BYTES) { "备份超过 8 MB，无法导出" }
            resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                ?: throw IllegalStateException("无法写入备份文件")
        }

    suspend fun review(uri: Uri?, library: BackupSnapshot): RestoreSession = withContext(Dispatchers.IO) {
        val text = if (uri == null) draft.source() else resolver.openInputStream(uri)?.use(SafLearningFiles::readText)
            ?: throw IllegalStateException("无法读取备份文件")
        val doc = JSONObject(text)
        val key = textFingerprint(text)
        val matches = BackupMatches(doc, library.rows, draft.choices(key))
        library.backup().validateDraft(doc)
        if (uri != null || draft.keyMissing(key)) draft.saveSource(text, key)
        RestoreSession(key, doc, matches)
    }

    suspend fun choose(session: RestoreSession, library: BackupSnapshot, old: String, local: LocalBackupTrack) =
        withContext(Dispatchers.IO) {
            draft.choose(session.key, old, local)
            refresh(session, library)
        }

    private fun refresh(session: RestoreSession, library: BackupSnapshot) =
        RestoreSession(session.key, session.doc, BackupMatches(session.doc, library.rows, draft.choices(session.key)))

    suspend fun restore(session: RestoreSession, library: BackupSnapshot): RestoreReport = withContext(Dispatchers.IO) {
        check(!draft.keyMissing(session.key)) { "当前备份已更改，请重新选择" }
        val result = library.backup().restore(session.doc, draft.choices(session.key))
        val prefs = result.preferences.takeUnless { draft.alreadyApplied(session.key) }
        settings.restoreLibrary(result.favorites, prefs?.takeIf { it.has("treeMode") }?.optBoolean("treeMode"))
        val roots = hashSetOf<String>()
        for (row in library.rows.values) {
            var path = LibraryBackup.folderPath(row)
            while (path.isNotEmpty() && roots.add(path)) path = path.substringBeforeLast('/', "")
        }
        val works = store.study.list("works")
        val lost = (0 until works.length()).map(works::getJSONObject)
            .filter { it.getString("key") !in roots }.map { it.getString("name") }
        RestoreReport(prefs, result.deferredLists, lost, store.pendingProgress.length(), result.missing.isNotEmpty())
    }

    /** Advance the draft only after the playback settings have been applied successfully. */
    suspend fun finish(session: RestoreSession, library: BackupSnapshot, partial: Boolean): RestoreSession? =
        withContext(Dispatchers.IO) {
            check(!draft.keyMissing(session.key)) { "当前备份已更改，请重新选择" }
            if (partial) {
                draft.markApplied(session.key)
                refresh(session, library)
            } else {
                draft.clear()
                null
            }
        }
}
