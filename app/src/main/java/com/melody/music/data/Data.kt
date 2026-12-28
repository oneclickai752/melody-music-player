package com.melody.music.data

import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    val uri: Uri,
    val artUri: Uri?,
    val dateAdded: Long,
)

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val artUri: Uri?,
    val songs: List<Song>,
)

data class Artist(
    val name: String,
    val songs: List<Song>,
    val albums: List<Album>,
) {
    val artUri: Uri? get() = songs.firstOrNull()?.artUri
}

data class Playlist(
    val id: Long,
    val name: String,
    val songIds: List<Long>,
    val created: Long,
)

private val ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")

object MusicRepository {
    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _scanned = MutableStateFlow(false)
    val scanned: StateFlow<Boolean> = _scanned.asStateFlow()

    @Volatile
    private var byId: Map<Long, Song> = emptyMap()

    fun song(id: Long): Song? = byId[id]

    suspend fun scan(context: Context) {
        val list = withContext(Dispatchers.IO) { query(context) }
        byId = list.associateBy { it.id }
        _songs.value = list
        _scanned.value = true
    }

    private fun query(context: Context): List<Song> {
        val out = ArrayList<Song>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 5000"
        try {
            context.contentResolver.query(
                collection, projection, selection, null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val albumId = c.getLong(albumIdCol)
                    val rawArtist = c.getString(artistCol)
                    val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Unknown artist" else rawArtist
                    val title = c.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: c.getString(nameCol)?.substringBeforeLast('.') ?: "Unknown"
                    out += Song(
                        id = id,
                        title = title,
                        artist = artist,
                        album = c.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "Unknown album",
                        albumId = albumId,
                        duration = c.getLong(durCol),
                        uri = ContentUris.withAppendedId(collection, id),
                        artUri = ContentUris.withAppendedId(ART_BASE, albumId),
                        dateAdded = c.getLong(dateCol),
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun albums(songs: List<Song>): List<Album> =
        songs.groupBy { it.albumId }.map { (id, s) ->
            val first = s.first()
            val artists = s.map { it.artist }.distinct()
            Album(id, first.album, if (artists.size > 1) "Various artists" else first.artist, first.artUri, s)
        }.sortedBy { it.title.lowercase() }

    fun artists(songs: List<Song>): List<Artist> {
        val albums = albums(songs)
        return songs.groupBy { it.artist }.map { (name, s) ->
            val ids = s.map { it.albumId }.toSet()
            Artist(name, s, albums.filter { it.id in ids })
        }.sortedBy { it.name.lowercase() }
    }
}

object LibraryStore {
    private lateinit var prefs: SharedPreferences

    private val _liked = MutableStateFlow<List<Long>>(emptyList())
    val liked: StateFlow<List<Long>> = _liked.asStateFlow()

    private val _recent = MutableStateFlow<List<Long>>(emptyList())
    val recent: StateFlow<List<Long>> = _recent.asStateFlow()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        _liked.value = readIds("liked")
        _recent.value = readIds("recent")
        _playlists.value = readPlaylists()
    }

    private fun readIds(key: String): List<Long> = try {
        val arr = JSONArray(prefs.getString(key, "[]"))
        List(arr.length()) { arr.getLong(it) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun writeIds(key: String, ids: List<Long>) {
        prefs.edit().putString(key, JSONArray(ids).toString()).apply()
    }

    private fun readPlaylists(): List<Playlist> = try {
        val arr = JSONArray(prefs.getString("playlists", "[]"))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            val ids = o.getJSONArray("songs")
            Playlist(o.getLong("id"), o.getString("name"), List(ids.length()) { i -> ids.getLong(i) }, o.optLong("created"))
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun savePlaylists(list: List<Playlist>) {
        _playlists.value = list
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id); put("name", p.name); put("created", p.created)
                put("songs", JSONArray(p.songIds))
            })
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    fun isLiked(id: Long) = id in _liked.value

    /** @return true if the song is now liked */
    fun toggleLike(id: Long): Boolean {
        val cur = _liked.value
        val now = if (id in cur) cur - id else listOf(id) + cur
        _liked.value = now
        writeIds("liked", now)
        return id in now
    }

    fun addRecent(id: Long) {
        val now = (listOf(id) + _recent.value.filter { it != id }).take(60)
        _recent.value = now
        writeIds("recent", now)
    }

    fun playlist(id: Long) = _playlists.value.firstOrNull { it.id == id }

    fun createPlaylist(name: String): Long {
        val id = System.currentTimeMillis()
        savePlaylists(listOf(Playlist(id, name, emptyList(), id)) + _playlists.value)
        return id
    }

    fun renamePlaylist(id: Long, name: String) =
        savePlaylists(_playlists.value.map { if (it.id == id) it.copy(name = name) else it })

    fun deletePlaylist(id: Long) = savePlaylists(_playlists.value.filter { it.id != id })

    /** @return false if it was already in the playlist */
    fun addToPlaylist(id: Long, songId: Long): Boolean {
        val p = playlist(id) ?: return false
        if (songId in p.songIds) return false
        savePlaylists(_playlists.value.map { if (it.id == id) it.copy(songIds = it.songIds + songId) else it })
        return true
    }

    fun removeFromPlaylist(id: Long, songId: Long) =
        savePlaylists(_playlists.value.map { if (it.id == id) it.copy(songIds = it.songIds - songId) else it })
}
