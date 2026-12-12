package com.github.anrimian.musicplayer.ui.v12

import android.net.Uri
import androidx.lifecycle.lifecycleScope
import com.github.anrimian.musicplayer.R
import com.github.anrimian.musicplayer.data.listening.BackupRepository
import com.github.anrimian.musicplayer.data.listening.LocalBackupTrack
import com.github.anrimian.musicplayer.data.listening.RestoreSession
import kotlinx.coroutines.launch

internal class PlayerBackupFlow(
    private val host: PlayerV12Activity,
    private val repository: BackupRepository,
    private val screen: NativePlayerScreen,
    private val pickBackup: () -> Unit
) {
    private val state get() = host.uiModel.state.value
    var busy = false
        private set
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
            val prefs = state.prefs.backup().put("treeMode", state.library.browser.tree)
            repository.export(uri, host.backupSnapshot(), prefs, host.liveBackupPosition())
            screen.prompts.message("导出备份", "备份文件已保存。")
        }
    }
    fun startRestore() {
        if (!repository.hasDraft) pickBackup()
        else screen.menu("恢复备份", listOf(
            SheetAction("继续上次匹配", R.drawable.dls_refresh) { reviewBackup(null) },
            SheetAction("选择其他备份", R.drawable.dls_folder, pickBackup)
        ))
    }
    internal val hasRestoreDraft get() = repository.hasDraft
    internal fun resumeRestore() {
        if (repository.hasDraft && !state.library.loading && state.library.error.isEmpty())
            reviewBackup(null, reopen = true)
    }
    fun reviewBackup(uri: Uri?, reopen: Boolean = false) = backupOperation {
        val session = repository.review(uri, host.backupSnapshot())
        restoreSession = session
        if (!reopen) {
            if (uri != null && session.matches.unresolved.isEmpty()) applyRestore(session)
            else screen.go(Page.RestoreReview)
        }
    }
    internal fun chooseBackupTrack(old: String, local: LocalBackupTrack) = backupOperation {
        val session = restoreSession ?: return@backupOperation
        restoreSession = repository.choose(session, host.backupSnapshot(), old, local)
        if (screen.route == Destination(Page.RestoreTrack, old)) screen.back()
    }
    internal fun finishRestore() = backupOperation { restoreSession?.let { applyRestore(it) } }
    private suspend fun applyRestore(session: RestoreSession) {
        val result = repository.restore(session, host.backupSnapshot())
        result.preferences?.let(host::restorePreferences)
        host.reloadRestoredData()
        val partial = result.partial
        val message = buildString {
            append(if (partial) "已恢复可匹配的资料，剩余音轨可继续补选。" else "恢复完成。")
            if (result.deferredLists.isNotEmpty()) append("\n等待补选的歌单有 " + result.deferredLists.joinToString("、"))
            if (result.lostWorks.isNotEmpty()) append("\n请在作品库重新关联 " + result.lostWorks.joinToString("、"))
            if (result.pendingProgress > 0) append("\n仍有 ${result.pendingProgress} 条续听进度等待匹配。")
        }
        restoreSession = repository.finish(session, host.backupSnapshot(), partial)
        if (partial) screen.go(Page.RestoreReview)
        else if (screen.route.page == Page.RestoreReview) screen.back()
        screen.prompts.message("恢复结果", message, if (partial) "继续匹配" else "完成")
    }
}
