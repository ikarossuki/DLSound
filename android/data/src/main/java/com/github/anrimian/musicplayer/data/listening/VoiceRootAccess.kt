package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.github.anrimian.musicplayer.core.library.VoiceRoot

/** Release only grants originally acquired by this feature and still owned by it. */
class VoiceRootAccess(context: Context, private val store: LearningStore) {
    private val resolver = context.applicationContext.contentResolver
    private val prefs = context.playerPreferences()
    private val key = LearningStore.VOICE_ROOTS_KEY
    private val uris get() = prefs.getStringSet(key, emptySet()).orEmpty().toSet()

    fun entries(previous: List<VoiceRoot>) = uris.sorted().map { value ->
        previous.find { it.uri == value } ?: VoiceRoot(value,
            runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(value)) }
                .getOrDefault(value).substringAfterLast('/').substringAfterLast(':'))
    }

    fun add(uri: Uri) {
        val existing = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val edit = prefs.edit().putStringSet(key, uris + uri.toString())
        if (!existing) edit.putBoolean("voice-grant/$uri", true)
        edit.apply()
    }

    fun remove(uri: String) {
        val owned = prefs.getBoolean("voice-grant/$uri", false)
        val inUse = uri == store.treeUri || uri == prefs.getString("lastAudioTree", null)
        val edit = prefs.edit().putStringSet(key, uris - uri)
        if (owned && !inUse) {
            runCatching { resolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            edit.remove("voice-grant/$uri")
        }
        edit.apply()
    }
}
