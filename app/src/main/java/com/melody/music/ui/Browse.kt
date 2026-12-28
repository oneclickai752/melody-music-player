package com.melody.music.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melody.music.data.Album
import com.melody.music.data.Artist
import com.melody.music.data.LibraryStore
import com.melody.music.data.MusicRepository
import com.melody.music.data.Song
import com.melody.music.playback.PlayerConnection
import kotlinx.coroutines.launch
import java.util.Calendar

// ================================================================ HOME

data class Mix(val title: String, val subtitle: String, val songs: List<Song>, val art: Uri?, val color: Color)

private val mixColors = listOf(
    Color(0xFF1ED760), Color(0xFFE8115B), Color(0xFF509BF5), Color(0xFFFFC864),
    Color(0xFFAF2896), Color(0xFFF59B23),
)

fun buildMixes(songs: List<Song>, artists: List<Artist>): List<Mix> {
    if (songs.isEmpty()) return emptyList()
    val out = mutableListOf<Mix>()
    artists.take(6).forEachIndexed { i, a ->
        val own = a.songs.toSet()
        val others = songs.filter { it !in own }.shuffled().take(25)
        val related = others.map { it.artist }.distinct().take(2)
        out += Mix(
            "Daily Mix ${i + 1}",
            (listOf(a.name) + related).joinToString(", ") + " and more",
            (a.songs + others).shuffled(), a.artUri, mixColors[i % mixColors.size]
        )
    }
    out += Mix("Discover Weekly", "Your weekly mixtape of tracks from your library",
        songs.shuffled().take(30), songs.random().artUri, Color(0xFF7358FF))
    out += Mix("On Repeat", "Songs you can't get enough of",
        songs.shuffled().take(30), songs.random().artUri, Color(0xFFE91429))
    return out
}

private fun greeting(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 5 -> "Good night"
        h < 12 -> "Good morning"
        h < 18 -> "Good afternoon"
        else -> "Good evening"
    }
}

private data class QuickTile(val title: String, val art: @Composable (Modifier) -> Unit, val onClick: () -> Unit)

@Composable
fun HomeScreen(nav: Nav) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val scanned by MusicRepository.scanned.collectAsStateWithLifecycle()
    val recentIds by LibraryStore.recent.collectAsStateWithLifecycle()
    val playlists by LibraryStore.playlists.collectAsStateWithLifecycle()
    val albums = remember(songs) { MusicRepository.albums(songs) }
    val artists = remember(songs) { MusicRepository.artists(songs).sortedByDescending { it.songs.size } }
    val recentSongs = remember(recentIds, songs) { recentIds.mapNotNull { MusicRepository.song(it) } }
    val seenIds by LibraryStore.seen.collectAsStateWithLifecycle()
    val newSongs = remember(songs, seenIds) {
        if (seenIds.isEmpty()) emptyList() else songs.filter { it.id !in seenIds }.sortedByDescending { it.dateAdded }
    }
    val recentlyAdded = remember(songs) { songs.sortedByDescending { it.dateAdded }.take(20) }
    val mixes = remember(songs, artists) { buildMixes(songs, artists) }
    var filter by rememberSaveable { mutableStateOf("All") }
    var sortMode by rememberSaveable { mutableStateOf("Newest") }
    var menuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sortedSongs = remember(songs, sortMode) {
        when (sortMode) {
            "Newest" -> songs.sortedByDescending { it.dateAdded }
            "Artist" -> songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            else -> songs.sortedBy { it.title.lowercase() }
        }
    }

    val tiles = remember(playlists, recentSongs, albums) {
        val list = mutableListOf<QuickTile>()
        list += QuickTile("Liked Songs", { LikedArt(it) }) { nav.liked() }
        playlists.take(3).forEach { p -> list += QuickTile(p.name, { m -> PlaylistArt(p.songIds, p.name, m, playlistId = p.id) }) { nav.playlist(p.id) } }
        val recentAlbums = recentSongs.distinctBy { it.albumId }.mapNotNull { s -> albums.firstOrNull { it.id == s.albumId } }
        (recentAlbums + albums).distinctBy { it.id }.forEach { a ->
            if (list.size < 8) list += QuickTile(a.title, { m -> ArtImage(customCover("album:${a.id}", a.artUri), m) }) { nav.album(a.id) }
        }
        list
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(340.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF3F2D7A), MColors.Bg)))
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.statusBarsPadding().padding(top = 12.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(greeting(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { nav.discover() }) { Icon(Icons.Rounded.CloudDownload, "Free music", tint = Color.White) }
                        IconButton(onClick = { nav.recent() }) { Icon(Icons.Rounded.History, "Recently played", tint = Color.White) }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
                            DropdownMenu(menuOpen, { menuOpen = false }, containerColor = MColors.Elevated) {
                                DropdownMenuItem({ Text("Equalizer") }, { menuOpen = false; nav.equalizer() }, leadingIcon = { Icon(Icons.Rounded.Equalizer, null) })
                                DropdownMenuItem({ Text("Rescan library") }, {
                                    menuOpen = false
                                    scope.launch { MusicRepository.scan(context); toast(context, "Library refreshed") }
                                }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                            }
                        }
                    }
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Songs", "Albums", "Artists").forEach { f -> Chip(f, filter == f) { filter = f } }
                    }
                }
            }

            if (!scanned && songs.isEmpty()) {
                item { Box(Modifier.fillMaxWidth().padding(64.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MColors.Green) } }
            } else if (scanned && songs.isEmpty()) {
                item { EmptyLibrary { scope.launch { MusicRepository.scan(context) } } }
            } else when (filter) {
                "Songs" -> {
                    item {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SwapVert, null, tint = MColors.Secondary, modifier = Modifier.size(20.dp))
                            listOf("Newest", "A–Z", "Artist").forEach { m -> Chip(m, sortMode == m) { sortMode = m } }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(songCount(songs.size), color = MColors.Secondary, modifier = Modifier.weight(1f))
                            ShufflePill { PlayerConnection.play(sortedSongs, -1, true, "LIBRARY", "All songs") }
                        }
                    }
                    items(sortedSongs.size, key = { sortedSongs[it].id }) { i ->
                        SongRow(sortedSongs[i], { PlayerConnection.play(sortedSongs, i, false, "LIBRARY", "All songs") })
                    }
                }
                "Albums" -> {
                    items(albums.chunked(2)) { row ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            row.forEach { a -> AlbumCard(a, Modifier.weight(1f)) { nav.album(a.id) } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                "Artists" -> {
                    items(artists.sortedBy { it.name.lowercase() }.chunked(3)) { row ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { a -> ArtistCard(a, Modifier.weight(1f)) { nav.artist(a.name) } }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                else -> {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            tiles.chunked(2).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { t -> QuickTileView(t, Modifier.weight(1f)) }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (newSongs.isNotEmpty()) {
                        item { SectionTitle("New in your library", action = "Play all") { PlayerConnection.play(newSongs, 0, false, "PLAYLIST", "New songs") } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(newSongs.take(30), key = { "new" + it.id }) { s ->
                                    SongCard(s) { PlayerConnection.play(newSongs, newSongs.indexOf(s), false, "PLAYLIST", "New songs") }
                                }
                            }
                        }
                    }
                    if (mixes.isNotEmpty()) {
                        item { SectionTitle("Made for you") }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(mixes) { m -> MixCard(m) { PlayerConnection.play(m.songs, 0, false, "PLAYLIST", m.title) } }
                            }
                        }
                    }
                    if (recentSongs.isNotEmpty()) {
                        item { SectionTitle("Jump back in", action = "Show all") { nav.recent() } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(recentSongs.take(15), key = { it.id }) { s ->
                                    SongCard(s) { PlayerConnection.play(recentSongs, recentSongs.indexOf(s), false, "PLAYLIST", "Recently played") }
                                }
                            }
                        }
                    }
                    if (recentlyAdded.isNotEmpty()) {
                        item { SectionTitle("Recently added", action = "Show all") { nav.recentlyAdded() } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(recentlyAdded, key = { it.id }) { s ->
                                    SongCard(s) { PlayerConnection.play(recentlyAdded, recentlyAdded.indexOf(s), false, "PLAYLIST", "Recently added") }
                                }
                            }
                        }
                    }
                    if (albums.isNotEmpty()) {
                        item { SectionTitle("Your albums", action = "Show all") { nav.albums() } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(albums.take(20), key = { it.id }) { a -> AlbumCard(a, Modifier.width(150.dp)) { nav.album(a.id) } }
                            }
                        }
                    }
                    if (artists.isNotEmpty()) {
                        item { SectionTitle("Your favourite artists", action = "Show all") { nav.artists() } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(artists.take(20), key = { it.name }) { a -> ArtistCard(a, Modifier.width(140.dp)) { nav.artist(a.name) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibrary(onRescan: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.LibraryMusic, null, tint = MColors.Secondary, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text("No music found", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Copy MP3 / M4A / FLAC files to your phone (e.g. the Music or Download folder), then tap Rescan.",
            color = MColors.Secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRescan, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
            Text("Rescan", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ShufflePill(onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MColors.Green).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Shuffle, null, tint = Color.Black, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Shuffle play", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun QuickTileView(t: QuickTile, modifier: Modifier) {
    Row(
        modifier.height(56.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.1f))
            .clickable(onClick = t.onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        t.art(Modifier.size(56.dp))
        Text(t.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun MixCard(m: Mix, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(150.dp).clip(RoundedCornerShape(4.dp))) {
            ArtImage(m.art, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), 48.dp, placeholderKey = m.title)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(8.dp).background(m.color))
            Box(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 14.dp)
                .clip(RoundedCornerShape(3.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text(m.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(m.subtitle, color = MColors.Secondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SongCard(s: Song, onClick: () -> Unit) {
    val seen by LibraryStore.seen.collectAsStateWithLifecycle()
    Column(Modifier.width(140.dp).clickable(onClick = onClick)) {
        Box {
            ArtImage(s.artUri, Modifier.size(140.dp), iconSize = 44.dp)
            if (s.id !in seen && seen.isNotEmpty()) NewBadge(Modifier.align(Alignment.TopStart).padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(s.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.artist, color = MColors.Secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun AlbumCard(a: Album, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        ArtImage(customCover("album:${a.id}", a.artUri), Modifier.fillMaxWidth().aspectRatio(1f), iconSize = 44.dp)
        Spacer(Modifier.height(8.dp))
        Text(a.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Album • ${a.artist}", color = MColors.Secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ArtistCard(a: Artist, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        ArtImage(a.artUri, Modifier.fillMaxWidth().aspectRatio(1f), CircleShape, 40.dp)
        Spacer(Modifier.height(8.dp))
        Text(a.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text("Artist", color = MColors.Secondary, fontSize = 12.sp)
    }
}

// ================================================================ SEARCH

private data class Category(val title: String, val color: Color, val art: Uri?, val onClick: () -> Unit)

@Composable
fun SearchScreen(nav: Nav) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val playlists by LibraryStore.playlists.collectAsStateWithLifecycle()
    val albums = remember(songs) { MusicRepository.albums(songs) }
    val artists = remember(songs) { MusicRepository.artists(songs) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    val focus = LocalFocusManager.current

    val categories = remember(songs, albums, artists) {
        val base = listOf(
            Category("Free music", Color(0xFF0D73EC), null) { nav.discover() },
            Category("Liked Songs", Color(0xFF8D67AB), null) { nav.liked() },
            Category("Recently added", Color(0xFF148A08), songs.maxByOrNull { it.dateAdded }?.artUri) { nav.recentlyAdded() },
            Category("All songs", Color(0xFFE8115B), songs.firstOrNull()?.artUri) { nav.allSongs() },
            Category("Albums", Color(0xFF1E3264), albums.firstOrNull()?.artUri) { nav.albums() },
            Category("Artists", Color(0xFFBA5D07), artists.firstOrNull()?.artUri) { nav.artists() },
            Category("Recently played", Color(0xFF477D95), null) { nav.recent() },
        )
        base + artists.sortedByDescending { it.songs.size }.take(8).map { a ->
            Category(a.name, fallbackColor(a.name), a.artUri) { nav.artist(a.name) }
        }
    }

    val q = query.trim().lowercase()
    val songHits = remember(q, songs) { if (q.isEmpty()) emptyList() else songs.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q) } }
    val artistHits = remember(q, artists) { if (q.isEmpty()) emptyList() else artists.filter { it.name.lowercase().contains(q) } }
    val albumHits = remember(q, albums) { if (q.isEmpty()) emptyList() else albums.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) } }
    val playlistHits = remember(q, playlists) { if (q.isEmpty()) emptyList() else playlists.filter { it.name.lowercase().contains(q) } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Search", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 12.dp))
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(6.dp))
                .background(Color.White).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = Color.Black, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("What do you want to listen to?", color = Color(0xFF535353), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(Color.Black), modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(Icons.Rounded.Close, "Clear", tint = Color.Black, modifier = Modifier.clickable { query = ""; focus.clearFocus() })
            }
        }

        if (q.isEmpty()) {
            LazyVerticalGrid(
                GridCells.Fixed(2), contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(span = { GridItemSpan(2) }) {
                    Text("Browse all", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                items(categories) { c -> CategoryCard(c) }
            }
        } else {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Songs", "Artists", "Albums", "Playlists").forEach { f -> Chip(f, filter == f) { filter = f } }
            }
            val nothing = songHits.isEmpty() && artistHits.isEmpty() && albumHits.isEmpty() && playlistHits.isEmpty()
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (nothing) item {
                    Column(Modifier.fillMaxWidth().padding(top = 60.dp, start = 32.dp, end = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Couldn't find \"$query\"", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Text("Try searching again using a different spelling or keyword.", color = MColors.Secondary, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = { focus.clearFocus(); nav.discover(query.trim()) },
                            colors = ButtonDefaults.buttonColors(containerColor = MColors.Green, contentColor = Color.Black)
                        ) {
                            Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Search free music online", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (filter == "All" || filter == "Artists") items(artistHits.take(if (filter == "All") 3 else 100), key = { "ar" + it.name }) { a ->
                    ResultRow(a.artUri, a.name, "Artist", circle = true) { focus.clearFocus(); nav.artist(a.name) }
                }
                if (filter == "All" || filter == "Albums") items(albumHits.take(if (filter == "All") 3 else 100), key = { "al" + it.id }) { a ->
                    ResultRow(customCover("album:${a.id}", a.artUri), a.title, "Album • ${a.artist}") { focus.clearFocus(); nav.album(a.id) }
                }
                if (filter == "All" || filter == "Playlists") items(playlistHits, key = { "pl" + it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); nav.playlist(p.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        PlaylistArt(p.songIds, p.name, Modifier.size(50.dp), playlistId = p.id)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(p.name, color = Color.White, fontSize = 16.sp)
                            Text("Playlist", color = MColors.Secondary, fontSize = 14.sp)
                        }
                    }
                }
                if (filter == "All" || filter == "Songs") items(songHits.size, key = { "s" + songHits[it].id }) { i ->
                    SongRow(songHits[i], { focus.clearFocus(); PlayerConnection.play(songHits, i, false, "SEARCH", "\"$query\"") })
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(c: Category) {
    Box(Modifier.height(100.dp).clip(RoundedCornerShape(6.dp)).background(c.color).clickable(onClick = c.onClick)) {
        Text(c.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(12.dp).fillMaxWidth(0.7f))
        Box(Modifier.align(Alignment.BottomEnd).offset(x = 18.dp, y = 4.dp).rotate(25f)) {
            if (c.title == "Liked Songs") LikedArt(Modifier.size(64.dp), 30.dp)
            else ArtImage(c.art, Modifier.size(64.dp), iconSize = 30.dp, placeholderKey = c.title)
        }
    }
}

@Composable
private fun ResultRow(art: Uri?, title: String, subtitle: String, circle: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ArtImage(art, Modifier.size(50.dp), if (circle) CircleShape else RoundedCornerShape(4.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = MColors.Secondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ================================================================ LIBRARY

private sealed class LibItem(val key: String, val name: String, val sortTime: Long) {
    class Liked(val count: Int) : LibItem("liked", "Liked Songs", Long.MAX_VALUE)
    class Pl(val p: com.melody.music.data.Playlist) : LibItem("p${p.id}", p.name, p.created)
    class Al(val a: Album) : LibItem("a${a.id}", a.title, a.songs.maxOf { it.dateAdded } * 1000)
    class Ar(val a: Artist) : LibItem("r${a.name}", a.name, a.songs.maxOf { it.dateAdded } * 1000)
}

@Composable
fun LibraryScreen(nav: Nav) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val liked by LibraryStore.liked.collectAsStateWithLifecycle()
    val playlists by LibraryStore.playlists.collectAsStateWithLifecycle()
    val albums = remember(songs) { MusicRepository.albums(songs) }
    val artists = remember(songs) { MusicRepository.artists(songs) }
    var filter by rememberSaveable { mutableStateOf("") }
    var alphabetical by rememberSaveable { mutableStateOf(false) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val libItems = remember(liked, playlists, albums, artists, filter, alphabetical, query) {
        val all = mutableListOf<LibItem>()
        if (filter == "" || filter == "Playlists") {
            all += LibItem.Liked(liked.size)
            playlists.forEach { all += LibItem.Pl(it) }
        }
        if (filter == "" || filter == "Albums") albums.forEach { all += LibItem.Al(it) }
        if (filter == "" || filter == "Artists") artists.forEach { all += LibItem.Ar(it) }
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
        if (alphabetical) filtered.sortedWith(compareBy<LibItem> { it !is LibItem.Liked }.thenBy { it.name.lowercase() })
        else filtered.sortedByDescending { it.sortTime }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(MColors.Green), contentAlignment = Alignment.Center) {
                Text("M", color = Color.Black, fontWeight = FontWeight.Bold)
            }
            Text("Your Library", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 12.dp))
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(Icons.Rounded.Search, "Search library", tint = Color.White)
            }
            IconButton(onClick = { Sheets.createPlaylist = true }) { Icon(Icons.Rounded.Add, "Create playlist", tint = Color.White) }
        }
        if (searching) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(4.dp))
                .background(MColors.Highlight).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = MColors.Secondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search in Your Library", color = MColors.Secondary, fontSize = 14.sp)
                    BasicTextField(query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp), cursorBrush = SolidColor(MColors.Green),
                        modifier = Modifier.fillMaxWidth())
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (filter != "") {
                Box(Modifier.size(32.dp).clip(CircleShape).background(MColors.Highlight).clickable { filter = "" },
                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Clear filter", tint = Color.White, modifier = Modifier.size(18.dp)) }
                Chip(filter, true) { filter = "" }
            } else listOf("Playlists", "Albums", "Artists").forEach { f -> Chip(f, false) { filter = f } }
        }
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clickable { alphabetical = !alphabetical }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SwapVert, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (alphabetical) "Alphabetical" else "Recents", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { grid = !grid }) {
                Icon(if (grid) Icons.Rounded.ViewList else Icons.Rounded.GridView, "Toggle view", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }

        val open: (LibItem) -> Unit = { item ->
            when (item) {
                is LibItem.Liked -> nav.liked()
                is LibItem.Pl -> nav.playlist(item.p.id)
                is LibItem.Al -> nav.album(item.a.id)
                is LibItem.Ar -> nav.artist(item.a.name)
            }
        }
        if (grid) {
            LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(libItems, key = { it.key }) { item ->
                    Column(Modifier.clickable { open(item) }, horizontalAlignment = if (item is LibItem.Ar) Alignment.CenterHorizontally else Alignment.Start) {
                        LibArt(item, Modifier.fillMaxWidth().aspectRatio(1f), 36.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(item.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(libSubtitle(item), color = MColors.Secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(libItems, key = { it.key }) { item ->
                    Row(Modifier.fillMaxWidth().clickable { open(item) }.padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        LibArt(item, Modifier.size(64.dp), 28.dp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(item.name, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (item is LibItem.Liked) {
                                    Icon(Icons.Rounded.PushPin, null, tint = MColors.Green, modifier = Modifier.size(14.dp).rotate(45f))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(libSubtitle(item), color = MColors.Secondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun libSubtitle(item: LibItem) = when (item) {
    is LibItem.Liked -> "Playlist • ${songCount(item.count)}"
    is LibItem.Pl -> "Playlist • ${songCount(item.p.songIds.size)}"
    is LibItem.Al -> "Album • ${item.a.artist}"
    is LibItem.Ar -> "Artist"
}

@Composable
private fun LibArt(item: LibItem, modifier: Modifier, iconSize: androidx.compose.ui.unit.Dp) {
    when (item) {
        is LibItem.Liked -> LikedArt(modifier, iconSize)
        is LibItem.Pl -> PlaylistArt(item.p.songIds, item.p.name, modifier, iconSize, item.p.id)
        is LibItem.Al -> ArtImage(customCover("album:${item.a.id}", item.a.artUri), modifier, iconSize = iconSize)
        is LibItem.Ar -> ArtImage(item.a.artUri, modifier, CircleShape, iconSize)
    }
}
