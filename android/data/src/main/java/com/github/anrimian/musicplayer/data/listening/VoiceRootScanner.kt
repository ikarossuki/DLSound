package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.github.anrimian.musicplayer.core.library.CoverNames
import com.github.anrimian.musicplayer.core.library.VoiceRoot
import com.github.anrimian.musicplayer.core.library.VoiceWorks
import com.github.anrimian.musicplayer.core.library.canonicalTrackSource
import com.github.anrimian.musicplayer.core.library.libraryFolderPath
import com.github.anrimian.musicplayer.data.database.dao.compositions.CompositionsDao
import com.github.anrimian.musicplayer.data.database.entities.composition.VoiceDocument
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class VoiceRootScanner(private val context: Context, private val dao: CompositionsDao) {
    private val files = SafLearningFiles(context)
    private data class Folder(val uri: String, val path: String)

    suspend fun scan(roots: List<VoiceRoot>): List<VoiceRoot> = lock.withLock {
        val old = dao.voiceDocuments().associateBy { it.path }
        val media = dao.getLibraryFileLocations().associate { (libraryFolderPath(it.folder) + "/" + it.fileName) to it.id }
        val found = linkedMapOf<String, VoiceDocument>()
        val result = roots.map { entry ->
            try {
                val uri = files.root(entry.uri)
                val name = files.displayName(Uri.parse(uri)).ifBlank { entry.name }
                val physical = canonicalTrackSource(uri)
                val root = physical.takeIf { it.startsWith('/') } ?: "/SAF/" +
                    Uri.encode(Uri.parse(uri).authority + ":" + android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(uri))) + "/" + name.replace('/', '／')
                val listing = files.list(uri)
                val rootHasAudio = listing.any { !it.directory && it.audio }
                val children = listing.filter { it.directory }
                val versions = children.isNotEmpty() && children.all { VoiceWorks.versionName(it.name) }
                val covers = mutableMapOf<String,String>()
                val documents = mutableListOf<VoiceDocument>()
                val pending = ArrayDeque<Folder>().apply { add(Folder(uri,root)) }
                val seen = hashSetOf<String>()
                while (pending.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    val dir = pending.removeFirst()
                    if (!seen.add(dir.uri)) continue
                    val items = if (dir.uri == uri) listing else files.list(dir.uri)
                    val cover = CoverNames.choose(items.filterNot { it.directory }.map { it.name })
                    covers[dir.path] = items.firstOrNull { !it.directory && it.name == cover }?.uri.orEmpty()
                    val work = VoiceWorks.rootFor(root, dir.path, rootHasAudio, versions)
                    for (item in items) {
                        currentCoroutineContext().ensureActive()
                        val path = dir.path + "/" + item.name.replace('/', '／')
                        if (item.directory) pending.add(Folder(item.uri,path))
                        else if (item.audio) {
                            val previous = old[path]
                            val duration = previous?.takeIf { it.size == item.size && it.modified == item.modified && it.duration > 0 }?.duration
                                ?: duration(item.uri)
                            documents += VoiceDocument(path,0,item.uri,dir.uri,work,covers[dir.path].orEmpty(),
                                covers[work].orEmpty(),item.size,item.modified,duration)
                        }
                    }
                }
                documents.forEach { found.putIfAbsent(it.path,it) }
                entry.copy(name=name,error="")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { entry.copy(error="无法读取，请检查存储设备或重新授权") }
        }
        currentCoroutineContext().ensureActive()
        dao.syncVoiceDocuments(found.values.toList(),media)
        result
    }

    private fun duration(uri: String): Long {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(context,Uri.parse(uri))
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) { 0L } finally { reader.release() }
    }

    private companion object { val lock = Mutex() }
}
