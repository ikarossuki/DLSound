package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.content.SharedPreferences
import com.github.anrimian.musicplayer.core.library.BrowserLocation
import com.github.anrimian.musicplayer.core.library.LibraryCatalog
import com.github.anrimian.musicplayer.core.library.LibrarySort
import org.json.JSONObject

internal fun Context.playerPreferences(): SharedPreferences =
    getSharedPreferences("dlsound-player", Context.MODE_PRIVATE)

/** Owns the installation's player keys. Existing installs and DLSound/1 backups share this format. */
class PlayerSettingsStore(private val values: SharedPreferences) {
    constructor(context: Context) : this(context.applicationContext.playerPreferences())

    var layout: String?
        get() = values.getString("layoutMode", null)
        set(value) { values.edit().putString("layoutMode", value).apply() }

    var sort: LibrarySort
        get() = LibrarySort.from(values.getString("librarySort", "default"))
        set(value) { values.edit().putString("librarySort", value.id).apply() }

    var browser: BrowserLocation
        get() {
            val encoded = values.getString("folderBrowser", null) ?: return BrowserLocation()
            val row = runCatching { JSONObject(encoded) }.getOrNull() ?: return BrowserLocation()
            return BrowserLocation(row.optBoolean("tree"), if (row.isNull("path")) "" else row.optString("path"))
        }
        set(value) { values.edit().putString("folderBrowser", value.encode()).apply() }

    var lastAudioTree: String?
        get() = values.getString("lastAudioTree", null)
        set(value) { values.edit().putString("lastAudioTree", value).apply() }

    var previousRepeat: Int?
        get() = if (values.contains("sleep-previous-repeat")) values.getInt("sleep-previous-repeat", 0) else null
        set(value) {
            values.edit().apply {
                if (value == null) remove("sleep-previous-repeat") else putInt("sleep-previous-repeat", value)
            }.apply()
        }

    fun recordPermissions(grants: Map<String, Boolean>) {
        val edit = values.edit()
        grants.forEach { (permission, granted) -> edit.putBoolean("asked-$permission", !granted) }
        edit.apply()
    }

    fun previouslyDenied(permission: String) = values.getBoolean("asked-$permission", false)

    val favorites: Set<String> get() = values.getStringSet("favorites", emptySet()).orEmpty().toSet()

    fun toggleFavorite(catalog: LibraryCatalog, id: String) = synchronized(values) {
        values.edit().putStringSet("favorites", catalog.toggleFavorite(favorites, id)).apply()
    }

    /** Re-read the latest local favorites when applying an import, never when the picker opened. */
    fun restoreLibrary(imported: Set<String>, treeMode: Boolean?) = synchronized(values) {
        val changes = values.edit()
        if (treeMode != null) changes.putString("folderBrowser", BrowserLocation(treeMode).encode())
        changes.putStringSet("favorites", favorites + imported).apply()
    }

    private fun BrowserLocation.encode() = JSONObject().put("tree", tree).put("path", path).toString()
}
