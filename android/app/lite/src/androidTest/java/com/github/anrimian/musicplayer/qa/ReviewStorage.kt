package com.github.anrimian.musicplayer.qa

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import java.io.Closeable
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Give each run its own subtitle cache, preferences and legacy migration source. */
internal class ReviewStorage(base: Context) : ContextWrapper(base), Closeable {
    private val prefix = "review-" + UUID.randomUUID()
    private val directory = File(base.cacheDir, prefix).apply { check(mkdir()) }
    private val used = ConcurrentHashMap.newKeySet<String>()

    override fun getFilesDir() = directory
    override fun getApplicationInfo() = ApplicationInfo(baseContext.applicationInfo).also {
        it.dataDir = directory.path
    }

    override fun getSharedPreferences(name: String, mode: Int) =
        baseContext.getSharedPreferences("$prefix-$name", mode).also { used.add("$prefix-$name") }

    override fun close() {
        for (name in used) {
            // Complete pending apply() calls before removing this run's preferences.
            check(baseContext.getSharedPreferences(name, 0).edit().commit())
            check(baseContext.deleteSharedPreferences(name))
        }
        check(directory.deleteRecursively())
    }
}
