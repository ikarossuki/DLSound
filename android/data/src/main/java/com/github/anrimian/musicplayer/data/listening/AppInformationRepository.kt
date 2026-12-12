package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class BundledNotice(internal val file: String) {
    PLAYER("GPL-3.0.txt"), KUROMOJI("kuromoji-LICENSE.md"), DICTIONARY("kuromoji-NOTICE.md")
}

data class ReleaseStatus(val latestTag: String, val newer: Boolean)

internal fun releaseStatus(installed: String, tag: String): ReleaseStatus {
    fun parts(version: String): List<Int> {
        val fields = version.removePrefix("v").split('.')
        require(fields.size == 3 && fields.all { it.isNotBlank() && it.all(Char::isDigit) })
        return fields.map(String::toInt)
    }
    val current = parts(installed.substringBefore('-'))
    val published = parts(tag)
    val difference = current.indices.firstOrNull { published[it] != current[it] }
    return ReleaseStatus(tag, difference != null && published[difference] > current[difference])
}

/** Bundled licenses work offline. Only a user-initiated update check calls GitHub. */
class AppInformationRepository(context: Context) {
    private val assets = context.applicationContext.assets
    val releasePage = "https://github.com/ikarossuki/DLSound/releases/latest"
    private val endpoint = "https://api.github.com/repos/ikarossuki/DLSound/releases/latest"

    suspend fun readNotice(notice: BundledNotice): String = withContext(Dispatchers.IO) {
        assets.open("himitsu/licenses/${notice.file}").bufferedReader().use { it.readText() }
    }

    suspend fun latest(installed: String): ReleaseStatus? = withContext(Dispatchers.IO) {
        val connection = URL(endpoint).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 7000
            connection.readTimeout = 7000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "DL-Sound/$installed")
            val status = connection.responseCode
            if (status == 404) return@withContext null
            if (status != 200) throw IOException("GitHub HTTP $status")
            val tag = connection.inputStream.bufferedReader().use { JSONObject(it.readText()).getString("tag_name") }
            releaseStatus(installed, tag)
        } finally {
            connection.disconnect()
        }
    }
}
