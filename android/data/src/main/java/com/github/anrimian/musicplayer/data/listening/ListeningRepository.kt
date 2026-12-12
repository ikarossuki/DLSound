package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.ListeningHistory
import com.github.anrimian.musicplayer.core.library.VoiceRoot
import com.github.anrimian.musicplayer.core.library.WorkPosition
import com.github.anrimian.musicplayer.data.database.dao.compositions.CompositionsDao
import com.github.anrimian.musicplayer.data.database.entities.play_queue.FilePositionEntity
import com.github.anrimian.musicplayer.data.storage.source.ContentSourceHelper
import com.github.anrimian.musicplayer.domain.repositories.StorageSourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Android data boundary for a selected document tree, listening history and local art. */
class ListeningRepository(
    context: Context,
    private val dao: CompositionsDao,
    private val sources: StorageSourceRepository,
    private val content: ContentSourceHelper,
) : ListeningHistory {
    private val app = context.applicationContext
    private val scanner = VoiceRootScanner(app, dao)
    private val files = SafLearningFiles(app)
    private val artwork = LocalArtwork(app)
    private val artworkIo = Dispatchers.IO.limitedParallelism(2)

    suspend fun scan(roots: List<VoiceRoot>, positions: FolderPositions): List<VoiceRoot> =
        withContext(Dispatchers.IO) {
            scanner.scan(roots).also { VoiceProgress(dao, positions).restore() }
        }

    override suspend fun latest(ids: List<Long>): WorkPosition? = withContext(Dispatchers.IO) {
        ids.chunked(400).mapNotNull(dao::latestHeard)
            .maxWithOrNull(compareBy(FilePositionEntity::lastHeard, FilePositionEntity::audioId))
            ?.let { WorkPosition(it.audioId.toString(), it.trackPosition) }
    }

    /** Invoked on the subtitle worker. Preserve the pre-SAF identity used by corrections. */
    fun subtitleSource(id: Long, fallback: String): Pair<LearningFile, String?> {
        val source = requireNotNull(sources.getStorageSource(id).blockingGet()) { "file_unavailable" }
        val uri = content.identityUri(source).toString()
        val doc = dao.voiceDocument(id)
        if (doc != null) {
            val file = LearningFile(uri, doc.path.substringAfterLast('/'), false, doc.size, doc.modified,
                audio = true, parentDocument = Uri.parse(doc.parentUri))
            return file to doc.parentUri
        }
        val file = runCatching { content.getAsFile(source) }.getOrNull()
        return LearningFile(uri, file?.name ?: fallback, false, audio = true,
            parentDocument = file?.let(files::parentDocument)) to file?.let(files::readableParent)
    }

    suspend fun cover(track: AudioTrack, maxSize: Int, root: String, forWork: Boolean): Bitmap? =
        withContext(artworkIo) {
            artwork.find(track, root, forWork, maxSize)?.let { return@withContext it }
            runCatching {
                val uri = track.id.toLongOrNull()?.let { id ->
                    content.createUri(requireNotNull(sources.getStorageSource(id).blockingGet()))
                } ?: Uri.parse(track.id)
                val retriever = MediaMetadataRetriever()
                val bytes = try {
                    retriever.setDataSource(app, uri)
                    retriever.embeddedPicture
                } finally {
                    retriever.release()
                }
                if (bytes == null || bytes.size > 8 * 1024 * 1024) return@runCatching null
                LocalArtwork.decode(maxSize) { bytes.inputStream() }
            }.getOrNull()
        }
}
