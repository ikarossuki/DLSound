package com.github.anrimian.musicplayer.data.database.entities.composition

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A device-local read grant. Never export these URIs to another device. */
@Entity(tableName = "voice_documents", indices = [Index(value = ["audioId"], unique = true)],
    foreignKeys = [ForeignKey(entity = CompositionEntity::class, parentColumns = ["id"],
        childColumns = ["audioId"], onDelete = ForeignKey.CASCADE)])
data class VoiceDocument(
    @PrimaryKey val path: String, val audioId: Long, val uri: String?, val parentUri: String,
    val workPath: String, val folderCover: String, val workCover: String,
    val size: Long, val modified: Long, val duration: Long
)
