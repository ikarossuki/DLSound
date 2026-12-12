package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.CoverNames
import com.github.anrimian.musicplayer.core.library.libraryFolderPath
import java.io.File
import java.io.InputStream

internal class LocalArtwork(private val context: Context) {
    private val files = SafLearningFiles(context)

    fun find(track: AudioTrack, work: String, forWork: Boolean, pixels: Int): Bitmap? {
        fun directory(path: String): String? {
            if (!path.startsWith('/') || path.startsWith("/SAF/")) return null
            return files.readableParent(File(path,"."))
        }
        fun best(folder: String?): String? {
            if (folder.isNullOrBlank()) return null
            return runCatching {
                val entries=files.list(folder).filterNot { it.directory }
                val name=CoverNames.choose(entries.map { it.name })
                entries.firstOrNull { it.name == name }?.uri
            }.getOrNull()
        }
        fun workImage() = track.workCover.takeIf { work == track.voiceWork && it.isNotBlank() }
            ?: best(directory(work))
        fun trackImage(): String? {
            if(track.folderCover.isNotBlank()) return track.folderCover
            val parent = track.parentDocument.takeIf(String::isNotBlank)?.let(Uri::parse)
            val folder = if(parent!=null && android.provider.DocumentsContract.isTreeUri(parent)) parent.toString()
                else parent?.let { runCatching { files.grantedParent(it) }.getOrNull() } ?: track.folder.takeUnless { it=="local" }?.let { directory(libraryFolderPath(it)) }
            return best(folder ?: track.id.takeIf { it.startsWith("file:") }?.let { Uri.parse(it).path }?.let { files.readableParent(File(it)) })
        }
        val candidates = if(forWork) sequenceOf(::workImage, ::trackImage) else sequenceOf(::trackImage, ::workImage)
        return candidates.mapNotNull { it() }.distinct().firstNotNullOfOrNull { uri ->
            runCatching { decode(pixels) { context.contentResolver.openInputStream(Uri.parse(uri)) } }.getOrNull()
        }
    }

    companion object {
        fun decode(pixels: Int, stream: () -> InputStream?): Bitmap? {
            val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            val bounds = stream() ?: return null
            bounds.use { BitmapFactory.decodeStream(it,null,options) }
            if(options.outWidth<=0 || options.outHeight<=0) return null
            options.inJustDecodeBounds=false
            options.inSampleSize=1
            val max=pixels.coerceIn(32,1536)
            while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize > max*2)
                options.inSampleSize*=2
            return stream()?.use { BitmapFactory.decodeStream(it,null,options) }
        }
    }
}
