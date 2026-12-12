package com.github.anrimian.musicplayer.ui.v12

import android.content.SharedPreferences
import android.net.Uri
import androidx.lifecycle.lifecycleScope
import com.github.anrimian.musicplayer.ui.learning.LearningStore
import com.github.anrimian.musicplayer.ui.learning.SafLearningFiles
import com.github.anrimian.musicplayer.ui.learning.textFingerprint
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class PlayerBackupFlow(
    private val host: PlayerV12Activity, private val store: LearningStore,
    private val preferences: SharedPreferences, private val screen: NativePlayerScreen,
    private val pickBackup: () -> Unit
) {
    private val state get() = host.uiModel.state.value
    var busy = false
        private set
    private val draft by lazy { RestoreDraft(host) }
    private var restoreSession: RestoreSession?
        get() = host.uiModel.restoreSession
        set(value) {
            host.uiModel.restoreSession = value
            host.uiModel.update { it.copy(restore = value?.matches) }
        }
    private fun backupOperation(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        host.lifecycleScope.launch {
            try { host.requireBackupCatalog(); block() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { host.error("备份操作未完成：" + (e.localizedMessage ?: "请检查文件权限")) }
            finally { busy = false }
        }
    }
    fun exportTo(uri: Uri?) {
        if (uri != null) backupOperation {
            val backup = host.libraryBackup()
            val prefs = state.prefs.backup()
            prefs.put("treeMode", state.library.browser.tree)
            val exportFavorites = preferences.getStringSet("favorites",emptySet()).orEmpty().toSet()
            val live = host.liveBackupPosition()
            withContext(Dispatchers.IO){
                val bytes=backup.export(prefs,exportFavorites,live).toString().toByteArray()
                require(bytes.size<=SafLearningFiles.MAX_BYTES) { "备份超过 8 MB，无法导出" }
                host.contentResolver.openOutputStream(uri,"wt")?.use { it.write(bytes) } ?: throw IllegalStateException("无法写入备份文件")
            }

            MaterialAlertDialogBuilder(host.dialogContext()).setTitle("导出备份").setMessage("备份文件已保存。").setPositiveButton("完成",null).show()
        }
    }
    fun startRestore() {
        if (!draft.exists) pickBackup()
        else screen.menu("恢复备份", listOf("继续上次匹配" to { reviewBackup(null) }, "选择其他备份" to pickBackup))
    }
    internal val hasRestoreDraft get() = draft.exists
    internal fun resumeRestore() {
        if (draft.exists && !state.library.loading && state.library.error.isEmpty())
            reviewBackup(null, reopen = true)
    }
    fun reviewBackup(uri: Uri?, reopen: Boolean = false) = backupOperation {
        val rows = host.backupRows()
        val backup = host.libraryBackup()
        val session = withContext(Dispatchers.IO) {
            val text = if (uri == null) draft.source() else host.contentResolver.openInputStream(uri)?.use(SafLearningFiles::readText)
                ?: throw IllegalStateException("无法读取备份文件")
            val doc = JSONObject(text)
            val key = textFingerprint(text)
            val matches = BackupMatches(doc, rows, draft.choices(key))
            backup.validateDraft(doc)
            if (uri != null || draft.keyMissing(key)) draft.saveSource(text,key)
            RestoreSession(key, doc, matches)
        }
        restoreSession = session
        if (!reopen) {
            if (uri != null && session.matches.unresolved.isEmpty()) applyRestore(session)
            else screen.go(Page.RestoreReview)
        }
    }
    internal fun chooseBackupTrack(old: String, local: LocalBackupTrack) = backupOperation {
        val session = restoreSession ?: return@backupOperation
        val rows = host.backupRows()
        val matches = withContext(Dispatchers.IO) {
            draft.choose(session.key, old, local)
            BackupMatches(session.doc, rows, draft.choices(session.key))
        }
        restoreSession = session.copy(matches = matches)
        if (screen.route == Destination(Page.RestoreTrack, old)) screen.back()
    }
    internal fun finishRestore() = backupOperation { restoreSession?.let { applyRestore(it) } }
    private suspend fun applyRestore(session: RestoreSession) {
        val backup = host.libraryBackup()
        val result = withContext(Dispatchers.IO) { backup.restore(session.doc, draft.choices(session.key)) }
        if (!draft.alreadyApplied(session.key)) {
            host.restorePreferences(result.preferences)
            if (result.preferences.has("treeMode")) preferences.edit().putString("folderBrowser",
                json("tree" to result.preferences.optBoolean("treeMode"),"path" to "").toString()).apply()
        }
        preferences.edit().putStringSet("favorites",LibraryBackup.mergedFavorites(preferences,result.favorites)).apply()
        host.reloadRestoredData()
        val locations = host.backupRows().values.map(LibraryBackup::folderPath).toSet()
        val roots = mutableSetOf<String>()
        for (location in locations) {
            var path = location
            while (path.isNotEmpty() && roots.add(path)) path = path.substringBeforeLast('/', "")
        }
        val works = store.study.list("works")
        val lostWorks = (0 until works.length()).map(works::getJSONObject).filter { it.getString("key") !in roots }
        val partial = result.missing.isNotEmpty()
        val message = buildString {
            append(if(partial) "已恢复可匹配的资料，剩余音轨可继续补选。" else "恢复完成。")
            if (result.deferredLists.isNotEmpty()) append("\n等待补选的歌单：" + result.deferredLists.joinToString("、"))
            if (lostWorks.isNotEmpty()) append("\n请在作品库重新关联目录：" + lostWorks.joinToString("、") { it.getString("name") })
            if (store.pendingProgress.length() > 0) append("\n仍有 ${store.pendingProgress.length()} 条续听进度等待匹配。")
        }
        if (partial) {
            val rows = host.backupRows()
            restoreSession = withContext(Dispatchers.IO) {
                draft.markApplied(session.key)
                session.copy(matches=BackupMatches(session.doc,rows,draft.choices(session.key)))
            }
            screen.go(Page.RestoreReview)
        } else {
            withContext(Dispatchers.IO) { draft.clear() }
            restoreSession = null
            if (screen.route.page == Page.RestoreReview) screen.back()
        }
        MaterialAlertDialogBuilder(host.dialogContext()).setTitle("恢复结果").setMessage(message)
            .setPositiveButton(if (partial) "继续匹配" else "完成",null).show()
    }
}
