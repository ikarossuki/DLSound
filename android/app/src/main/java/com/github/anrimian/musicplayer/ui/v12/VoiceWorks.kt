package com.github.anrimian.musicplayer.ui.v12

import java.util.Locale

internal data class DirectoryMetadata(val title: String, val rj: String, val circle: String, val actor: String)

internal object VoiceWorks {
    val rj = Regex("""(?i)(?<![a-z0-9])RJ\d{5,}(?!\d)""")
    private val cv = Regex("""(?i)[(（\[【]\s*CV\s*[.．:：]?\s*([^()（）\[\]【】]+?)\s*[)）\]】]""")
    private val prefix = Regex("""^(?:\[([^\[\]]+)]|【([^【】]+)】)\s*""")
    private val format = Regex("""(?i)(wav|mp3|mp4|m4a|flac|ogg|opus|aac|wma|pcm|binaural|ダミヘ|音声)(?:版)?(?:[ _-].*)?|(?:ver\.?|version|disc|disk|cd|track)[ _.-]*\d+|.*(?:効果音|SE)(?:あり|なし|有り|無し)""")
    private val nonCircle = Regex("""(?i)(?:\d{4}[-./年].*|\d{6,8}|DLsite|同人音声|ASMR|18禁|R-?18|全年齢)""")

    fun parse(directory: String): DirectoryMetadata {
        val id = rj.find(directory)?.value?.uppercase(Locale.ROOT).orEmpty()
        var text = rj.replace(directory, "").replace(Regex("""\[\s*]|【\s*】|\(\s*\)|（\s*）"""), " ").trim()
        val actors = cv.findAll(text).map { it.groupValues[1].trim() }.joinToString("、")
        text = cv.replace(text, " ").trim()
        val bracket = prefix.find(text)
        val candidate = bracket?.groupValues?.drop(1)?.firstOrNull(String::isNotBlank)?.trim().orEmpty()
        val circle = candidate.takeIf { it.isNotEmpty() && !format.matches(it) && !nonCircle.matches(it) &&
            bracket != null && text.substring(bracket.range.last + 1).isNotBlank() }.orEmpty()
        if (circle.isNotEmpty()) text = text.substring(requireNotNull(bracket).range.last + 1)
        val title = text.trim(' ', '-', '_', '　').replace(Regex("""[ \t]{2,}"""), " ").ifEmpty { id.ifEmpty { directory } }
        return DirectoryMetadata(title,id,circle,actors)
    }

    fun work(path: String, saved: Work? = null): Work = saved ?: parse(path.substringAfterLast('/')).let {
        Work(path,it.title,it.actor,it.circle)
    }

    fun rootFor(root: String, folder: String, rootHasAudio: Boolean, rootHasVersions: Boolean): String {
        val parts = folder.removePrefix(root).trim('/').split('/').filter(String::isNotEmpty)
        var path = root
        var recognized = root.takeIf { rj.containsMatchIn(root.substringAfterLast('/')) }
        for (part in parts) {
            path += "/" + part
            if (rj.containsMatchIn(part)) recognized = path
        }
        return recognized ?: if (parts.isEmpty() || rootHasAudio || rootHasVersions || versionName(parts.first())) root
            else root + "/" + parts.first()
    }
    fun versionName(name: String) = format.matches(name)
}

internal fun nearestWorkRoot(track: NativeAudio, saved: List<Work>): String {
    var path = libraryFolderPath(track.folder)
    while(path.isNotBlank()) {
        if(path==track.voiceWork || VoiceWorks.rj.containsMatchIn(path.substringAfterLast('/')) || saved.any {it.key==path}) return path
        path = path.substringBeforeLast('/',"")
    }
    return ""
}

internal object CoverNames {
    private val images = setOf("jpg","jpeg","png","webp")
    private val tokens = Regex("""\d+|\D+""")
    private fun priority(name: String): Int {
        val stem = name.substringBeforeLast('.').lowercase(Locale.ROOT)
        return when {
            stem == "cover" -> 0
            stem == "folder" -> 1
            stem == "front" -> 2
            "img_main" in stem -> 3
            "main" in stem -> 4
            stem == "jacket" -> 5
            else -> 6
        }
    }
    private fun compareNames(a: String, b: String): Int {
        val left = tokens.findAll(a.lowercase(Locale.ROOT)).iterator()
        val right = tokens.findAll(b.lowercase(Locale.ROOT)).iterator()
        while (left.hasNext() && right.hasNext()) {
            val x = left.next().value
            val y = right.next().value
            val diff = if (x[0] in '0'..'9' && y[0] in '0'..'9') {
                val n = x.trimStart('0')
                val m = y.trimStart('0')
                n.length.compareTo(m.length).takeIf { it != 0 } ?: n.compareTo(m)
            } else x.compareTo(y)
            if (diff != 0) return diff
        }
        return left.hasNext().compareTo(right.hasNext()).takeIf { it != 0 } ?: a.compareTo(b)
    }
    fun choose(names: Iterable<String>): String? = names.filter { it.substringAfterLast('.', "").lowercase(Locale.ROOT) in images }
        .minWithOrNull(compareBy<String>(::priority).thenComparator(::compareNames))
}

/** Room IDs referenced by saved queues remain usable, even if a second source appears later. */
internal fun mergeVoiceTracks(rows: List<NativeAudio>): List<NativeAudio> =
    rows.groupBy(::trackSource).values.flatMap { matches ->
        matches.firstOrNull { it.voiceWork.isNotEmpty() }?.let(::listOf) ?: matches
    }
