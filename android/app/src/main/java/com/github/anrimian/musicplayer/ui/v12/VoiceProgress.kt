package com.github.anrimian.musicplayer.ui.v12

import android.net.Uri
import android.provider.DocumentsContract
import com.github.anrimian.musicplayer.data.database.dao.compositions.CompositionsDao
import com.github.anrimian.musicplayer.data.database.entities.composition.VoiceDocument
import com.github.anrimian.musicplayer.data.database.entities.play_queue.FilePositionEntity
import com.github.anrimian.musicplayer.ui.learning.FolderPositions
import org.json.JSONArray

/** Share the old hand-picked folder identity with the normal queue's file_positions table. */
internal class VoiceProgress(private val dao: CompositionsDao, private val positions: FolderPositions) {
    private data class Key(val root: String, val relative: String, val size: Long)
    private fun key(row: JSONArray) = Key(row.getString(0),row.getString(1),row.getLong(2))
    private fun identity(doc: VoiceDocument): Key? {
        val uri=doc.uri?.let(Uri::parse) ?: return null
        val authority=uri.authority ?: return null
        if(authority=="com.android.externalstorage.documents") return Key(authority,DocumentsContract.getDocumentId(uri),doc.size)
        val tree=DocumentsContract.getTreeDocumentId(uri)
        val relative=doc.path.split('/').drop(4)
        return Key(authority+"/"+tree,JSONArray(relative).toString(),doc.size)
    }
    fun restore() {
        val saved=FolderPositions.read(positions.export()).associateBy(::key)
        val restored=dao.voiceDocuments().mapNotNull { doc->
            saved[identity(doc)]?.takeIf {it.getLong(4)>0}?.let { FilePositionEntity(doc.audioId,it.getLong(3),it.getLong(4)) }
        }
        if(restored.isNotEmpty()) dao.restorePositions(restored)
    }
    fun export(live: FilePositionEntity?): JSONArray {
        val saved=FolderPositions.read(positions.export()).associateBy(::key).toMutableMap()
        val documents=dao.voiceDocuments().associateBy {it.audioId}
        for(position in dao.filePositions()+listOfNotNull(live)) {
            val identity=documents[position.audioId]?.let(::identity) ?: continue
            if(position.lastHeard>(saved[identity]?.getLong(4) ?: 0L))
                saved[identity]=JSONArray(listOf(identity.root,identity.relative,identity.size,position.trackPosition,position.lastHeard))
        }
        return JSONArray(saved.values.toList())
    }
}
