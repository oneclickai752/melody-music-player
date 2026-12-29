package com.melody.music.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineItem(val id: String, val title: String, val creator: String) {
    val artUrl get() = "https://archive.org/services/img/$id"
}

data class OnlineTrack(
    val itemId: String,
    val file: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long,
) {
    val url: String get() = "https://archive.org/download/$itemId/${Uri.encode(file, "/")}"
    val artUrl: String get() = "https://archive.org/services/img/$itemId"
}

/** Free, legally shareable music from the Internet Archive (Creative Commons / public domain collections). */
object ArchiveApi {
    val cache = HashMap<String, OnlineItem>()

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "MelodyMusicPlayer/1.1")
        try {
            if (c.responseCode != 200) throw RuntimeException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun search(query: String, openOnly: Boolean = true): List<OnlineItem> = withContext(Dispatchers.IO) {
        val q = query.trim().replace("\"", " ")
        val lucene = if (openOnly)
            "($q) AND mediatype:audio AND (collection:netlabels OR collection:audio_music OR collection:opensource_audio) " +
                    "AND (licenseurl:*creativecommons* OR licenseurl:*publicdomain*)"
        else "($q) AND mediatype:audio"
        val url = "https://archive.org/advancedsearch.php?q=" + URLEncoder.encode(lucene, "UTF-8") +
                "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&sort%5B%5D=downloads+desc&rows=40&output=json"
        val docs = JSONObject(get(url)).getJSONObject("response").getJSONArray("docs")
        val out = ArrayList<OnlineItem>()
        for (i in 0 until docs.length()) {
            val d = docs.getJSONObject(i)
            val creator = d.opt("creator").let { if (it is JSONArray) it.optString(0) else it?.toString() } ?: ""
            val title = d.opt("title").let { if (it is JSONArray) it.optString(0) else it?.toString() } ?: d.getString("identifier")
            val item = OnlineItem(d.getString("identifier"), title, creator)
            cache[item.id] = item
            out += item
        }
        out
    }

    private fun parseLength(s: String?): Long {
        if (s.isNullOrBlank()) return 0
        return if (s.contains(":")) {
            s.split(":").map { it.toDoubleOrNull() ?: 0.0 }.fold(0.0) { acc, v -> acc * 60 + v }.times(1000).toLong()
        } else (s.toDoubleOrNull() ?: 0.0).times(1000).toLong()
    }

    private fun rank(format: String): Int = when {
        format.contains("VBR", true) -> 0
        format.contains("320") -> 1
        format.contains("256") -> 2
        format.contains("192") -> 3
        format.contains("128") -> 4
        else -> 5
    }

    suspend fun tracks(id: String, album: String, creator: String): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val files = JSONObject(get("https://archive.org/metadata/$id")).optJSONArray("files") ?: JSONArray()
        data class F(val name: String, val title: String, val artist: String, val len: Long, val size: Long, val rank: Int, val track: Int)
        val best = LinkedHashMap<String, F>()
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            val fmt = f.optString("format")
            val name = f.optString("name")
            if (!fmt.contains("MP3", true) || fmt.contains("ZIP", true) || !name.endsWith(".mp3", true)) continue
            val title = f.optString("title").ifBlank { name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ') }
            val key = f.optString("original").ifBlank { name.substringBeforeLast('.').removeSuffix("_64kb") }
            val cand = F(
                name, title, f.optString("creator").ifBlank { creator }, parseLength(f.optString("length")),
                f.optString("size").toLongOrNull() ?: 0L, rank(fmt), f.optString("track").substringBefore('/').toIntOrNull() ?: 9999
            )
            val old = best[key]
            if (old == null || cand.rank < old.rank) best[key] = cand
        }
        best.values.sortedWith(compareBy({ it.track }, { it.name })).take(150).map {
            OnlineTrack(id, it.name, it.title, it.artist.ifBlank { "Unknown artist" }, album, it.len, it.size)
        }
    }
}

data class DlState(val id: Long, val status: Int, val soFar: Long, val total: Long) {
    val done get() = status == DownloadManager.STATUS_SUCCESSFUL
    val failed get() = status == DownloadManager.STATUS_FAILED
    val active get() = !done && !failed
    /** 0..100, or -1 if the size is not known yet. */
    val percent get() = if (done) 100 else if (total > 0) ((soFar * 100) / total).toInt().coerceIn(0, 99) else -1
}

object Downloader {
    private val _states = MutableStateFlow<Map<String, DlState>>(emptyMap())
    val states: StateFlow<Map<String, DlState>> = _states.asStateFlow()
    private val scope = kotlinx.coroutines.MainScope()
    private var poller: kotlinx.coroutines.Job? = null

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().take(80)

    fun enqueue(context: Context, t: OnlineTrack) {
        val cur = _states.value[t.url]
        if (cur != null && !cur.failed) return
        val app = context.applicationContext
        val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val name = safe(if (t.artist != "Unknown artist") "${t.artist} - ${t.title}" else t.title)
        val req = DownloadManager.Request(Uri.parse(t.url))
            .setTitle(t.title)
            .setDescription("Melody • free music")
            .setMimeType("audio/mpeg")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "Melody/$name.mp3")
        val id = dm.enqueue(req)
        _states.value = _states.value + (t.url to DlState(id, DownloadManager.STATUS_PENDING, 0, t.sizeBytes))
        startPolling(app)
    }

    private fun startPolling(context: Context) {
        if (poller?.isActive == true) return
        poller = scope.launch {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            while (_states.value.values.any { it.active }) {
                val snapshot = _states.value
                val byId = snapshot.entries.filter { it.value.active }.associate { it.value.id to it.key }
                val updated = HashMap(snapshot)
                try {
                    dm.query(DownloadManager.Query().setFilterById(*byId.keys.toLongArray()))?.use { c ->
                        val idCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                        val stCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                        val soCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        val toCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        val seen = HashSet<Long>()
                        while (c.moveToNext()) {
                            val id = c.getLong(idCol); seen += id
                            val key = byId[id] ?: continue
                            val old = snapshot[key]!!
                            val total = c.getLong(toCol).takeIf { it > 0 } ?: old.total
                            updated[key] = DlState(id, c.getInt(stCol), c.getLong(soCol), total)
                        }
                        // download removed by the user from the system UI
                        byId.filterKeys { it !in seen }.values.forEach { updated[it] = snapshot[it]!!.copy(status = DownloadManager.STATUS_FAILED) }
                    }
                } catch (_: Throwable) {
                }
                _states.value = updated
                kotlinx.coroutines.delay(600)
            }
        }
    }
}
