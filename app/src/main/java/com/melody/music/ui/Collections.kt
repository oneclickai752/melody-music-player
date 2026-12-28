package com.melody.music.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melody.music.data.LibraryStore
import com.melody.music.data.MusicRepository
import com.melody.music.data.Song
import com.melody.music.playback.PlayerConnection

@Composable
fun CollectionScreen(
    nav: Nav,
    title: String,
    songs: List<Song>,
    sourceType: String,
    artUriIn: Uri?,
    subtitle: @Composable () -> Unit = {},
    baseColor: Color? = null,
    art: (@Composable (Modifier) -> Unit)? = null,
    playlistId: Long? = null,
    coverKey: String? = null,
    numbered: Boolean = false,
    showArtInRows: Boolean = true,
    artistStyle: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    emptyContent: (@Composable () -> Unit)? = null,
    footer: LazyListScope.() -> Unit = {},
) {
    val state by PlayerConnection.state.collectAsStateWithLifecycle()
    val artUri = if (coverKey != null) customCover(coverKey, artUriIn) else artUriIn
    val artColor by rememberArtColor(artUri, baseColor ?: fallbackColor(title))
    val color = baseColor ?: artColor
    val listState = rememberLazyListState()
    val showBar by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val playingThis = state.sourceName == title && state.sourceType == sourceType

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                if (artistStyle) {
                    Box(Modifier.fillMaxWidth().height(360.dp)) {
                        ArtImage(artUri, Modifier.fillMaxSize(), RectangleShape, 96.dp, placeholderKey = title)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.25f), 1f to MColors.Bg)))
                        Text(title, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black, maxLines = 2,
                            lineHeight = 46.sp, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp))
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(color, color.darken(0.5f), MColors.Bg)))
                            .statusBarsPadding().padding(top = 52.dp, start = 16.dp, end = 16.dp)
                    ) {
                        val artMod = Modifier.align(Alignment.CenterHorizontally).size(236.dp).shadow(24.dp, RoundedCornerShape(4.dp))
                        if (art != null) art(artMod) else ArtImage(artUri, artMod, iconSize = 80.dp, placeholderKey = title)
                        Spacer(Modifier.height(20.dp))
                        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        subtitle()
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.padding(start = 8.dp)) {
                        if (artistStyle) subtitle()
                        Text("${songCount(songs.size)} • ${formatTotal(songs)}", color = MColors.Secondary, fontSize = 13.sp)
                    }
                    actions()
                    Spacer(Modifier.weight(1f))
                    if (songs.isNotEmpty()) {
                        IconButton(onClick = { PlayerConnection.play(songs, -1, true, sourceType, title) }) {
                            Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (playingThis && state.shuffle) MColors.Green else MColors.Secondary,
                                modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        GreenPlayButton(playingThis && state.isPlaying) {
                            if (playingThis) PlayerConnection.togglePlay() else PlayerConnection.play(songs, 0, false, sourceType, title)
                        }
                    }
                }
            }
            if (songs.isEmpty() && emptyContent != null) item { emptyContent() }
            itemsIndexed(songs, key = { _, s -> s.id }) { i, s ->
                SongRow(s, { PlayerConnection.play(songs, i, false, sourceType, title) },
                    showArt = showArtInRows, number = if (numbered) i + 1 else null, playlistId = playlistId)
            }
            footer()
        }

        // Collapsing top bar
        Box(
            Modifier.fillMaxWidth()
                .background(if (showBar) color.darken(0.55f) else Color.Transparent)
                .statusBarsPadding().height(52.dp)
        ) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = if (showBar) 0f else 0.35f)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White)
                }
            }
            AnimatedVisibility(showBar, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 64.dp))
            }
        }
    }
}

@Composable
private fun SubtitleText(text: String, onClick: (() -> Unit)? = null) {
    Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
}

@Composable
fun AlbumScreen(nav: Nav, id: Long) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val album = remember(songs, id) { MusicRepository.albums(songs).firstOrNull { it.id == id } } ?: return MissingScreen(nav)
    val covers by LibraryStore.covers.collectAsStateWithLifecycle()
    val pickCover = rememberCoverPicker("album:$id")
    CollectionScreen(
        nav, album.title, album.songs, "ALBUM", album.artUri,
        coverKey = "album:$id",
        actions = {
            IconButton(onClick = pickCover) { Icon(Icons.Rounded.AddPhotoAlternate, "Change cover", tint = MColors.Secondary) }
            if (covers.containsKey("album:$id")) IconButton(onClick = { LibraryStore.removeCover("album:$id") }) {
                Icon(Icons.Rounded.RestartAlt, "Reset cover", tint = MColors.Secondary)
            }
        },
        subtitle = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtImage(customCover("album:$id", album.artUri), Modifier.size(22.dp), CircleShape, 12.dp)
                Spacer(Modifier.width(8.dp))
                SubtitleText(album.artist) { if (album.artist != "Various artists") nav.artist(album.artist) }
            }
            Text("Album", color = MColors.Secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        },
        numbered = true, showArtInRows = false,
    )
}

@Composable
fun ArtistScreen(nav: Nav, name: String) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val artist = remember(songs, name) { MusicRepository.artists(songs).firstOrNull { it.name == name } } ?: return MissingScreen(nav)
    CollectionScreen(
        nav, artist.name, artist.songs, "ARTIST", artist.artUri,
        subtitle = { Text("${artist.albums.size} albums", color = MColors.Secondary, fontSize = 13.sp) },
        artistStyle = true,
        footer = {
            if (artist.albums.isNotEmpty()) {
                item { SectionTitle("Albums") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(artist.albums, key = { it.id }) { a -> AlbumCard(a, Modifier.width(150.dp)) { nav.album(a.id) } }
                    }
                }
            }
        }
    )
}

@Composable
fun PlaylistScreen(nav: Nav, id: Long) {
    val playlists by LibraryStore.playlists.collectAsStateWithLifecycle()
    val all by MusicRepository.songs.collectAsStateWithLifecycle()
    val playlist = playlists.firstOrNull { it.id == id } ?: return MissingScreen(nav)
    val songs = remember(playlist.songIds, all) { playlist.songIds.mapNotNull { MusicRepository.song(it) } }
    var seed by remember { mutableIntStateOf(0) }
    val recs = remember(playlist.songIds, all, seed) {
        val ids = playlist.songIds.toSet()
        all.filter { it.id !in ids }.shuffled().take(10)
    }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val covers by LibraryStore.covers.collectAsStateWithLifecycle()
    val pickCover = rememberCoverPicker("playlist:$id")

    CollectionScreen(
        nav, playlist.name, songs, "PLAYLIST", songs.firstOrNull()?.artUri,
        coverKey = "playlist:$id",
        art = { m -> Box(m.clickable(onClick = pickCover)) { PlaylistArt(playlist.songIds, playlist.name, Modifier.fillMaxSize(), 80.dp, playlist.id)
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AddPhotoAlternate, "Change cover", tint = Color.White, modifier = Modifier.size(20.dp)) } } },
        subtitle = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(MColors.Green), contentAlignment = Alignment.Center) {
                    Text("M", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                SubtitleText("You")
            }
        },
        playlistId = playlist.id,
        actions = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Playlist options", tint = MColors.Secondary) }
                DropdownMenu(menu, { menu = false }, containerColor = MColors.Elevated) {
                    DropdownMenuItem({ Text("Change cover") }, { menu = false; pickCover() }, leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, null) })
                    if (covers.containsKey("playlist:$id")) DropdownMenuItem({ Text("Reset cover") }, { menu = false; LibraryStore.removeCover("playlist:$id") }, leadingIcon = { Icon(Icons.Rounded.RestartAlt, null) })
                    DropdownMenuItem({ Text("Rename") }, { menu = false; rename = true }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                    DropdownMenuItem({ Text("Delete playlist") }, { menu = false; delete = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                }
            }
        },
        emptyContent = {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Let's start building your playlist", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Add songs from the recommendations below, or from any song's ⋮ menu.", color = MColors.Secondary, fontSize = 13.sp)
            }
        },
        footer = {
            if (recs.isNotEmpty()) {
                item {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 8.dp)) {
                        Text("Recommended songs", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("From your library", color = MColors.Secondary, fontSize = 13.sp)
                    }
                }
                items(recs, key = { "rec" + it.id }) { s ->
                    SongRow(s, { PlayerConnection.play(listOf(s), 0, false, "PLAYLIST", playlist.name) }, trailing = {
                        IconButton(onClick = {
                            LibraryStore.addToPlaylist(playlist.id, s.id)
                            toast(context, "Added to ${playlist.name}")
                        }) { Icon(Icons.Rounded.AddCircleOutline, "Add", tint = Color.White) }
                    })
                }
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        OutlinedButton(onClick = { seed++ }) { Text("Refresh", color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    )

    if (rename) NameDialog("Edit playlist name", playlist.name, "Save", { rename = false }) { n ->
        LibraryStore.renamePlaylist(playlist.id, n); rename = false
    }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false },
        containerColor = MColors.Elevated,
        title = { Text("Delete playlist?") },
        text = { Text("\"${playlist.name}\" will be removed from Your Library.") },
        confirmButton = {
            TextButton(onClick = { delete = false; nav.back(); LibraryStore.deletePlaylist(playlist.id) }) {
                Text("Delete", color = MColors.Green, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Cancel", color = Color.White) } }
    )
}

@Composable
fun LikedScreen(nav: Nav) {
    val liked by LibraryStore.liked.collectAsStateWithLifecycle()
    val all by MusicRepository.songs.collectAsStateWithLifecycle()
    val songs = remember(liked, all) { liked.mapNotNull { MusicRepository.song(it) } }
    CollectionScreen(
        nav, "Liked Songs", songs, "PLAYLIST", null, baseColor = Color(0xFF5038A0),
        art = { m -> LikedArt(m, 90.dp) },
        subtitle = { SubtitleText("You") },
        emptyContent = {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Songs you like will appear here", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Save songs by tapping the heart icon.", color = MColors.Secondary, fontSize = 13.sp)
            }
        }
    )
}

@Composable
fun RecentScreen(nav: Nav) {
    val recent by LibraryStore.recent.collectAsStateWithLifecycle()
    val all by MusicRepository.songs.collectAsStateWithLifecycle()
    val songs = remember(recent, all) { recent.mapNotNull { MusicRepository.song(it) } }
    CollectionScreen(nav, "Recently played", songs, "PLAYLIST", songs.firstOrNull()?.artUri,
        baseColor = Color(0xFF477D95),
        art = { m -> Box(m.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFF477D95), Color(0xFF1E3264)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.History, null, tint = Color.White, modifier = Modifier.size(90.dp)) } },
        subtitle = { SubtitleText("Your listening history") })
}

@Composable
fun RecentlyAddedScreen(nav: Nav) {
    val all by MusicRepository.songs.collectAsStateWithLifecycle()
    val songs = remember(all) { all.sortedByDescending { it.dateAdded }.take(100) }
    CollectionScreen(nav, "Recently added", songs, "PLAYLIST", songs.firstOrNull()?.artUri,
        baseColor = Color(0xFF148A08),
        art = { m -> Box(m.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFF1ED760), Color(0xFF056952)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.NewReleases, null, tint = Color.White, modifier = Modifier.size(90.dp)) } },
        subtitle = { SubtitleText("Newest music on your phone") })
}

@Composable
fun AllSongsScreen(nav: Nav) {
    val all by MusicRepository.songs.collectAsStateWithLifecycle()
    CollectionScreen(nav, "All songs", all, "LIBRARY", all.firstOrNull()?.artUri,
        baseColor = Color(0xFFE8115B),
        art = { m -> Box(m.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFFE8115B), Color(0xFF8C1932)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(90.dp)) } },
        subtitle = { SubtitleText("Everything on your phone") })
}

@Composable
private fun GridScaffold(nav: Nav, title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
fun AlbumsGridScreen(nav: Nav) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val albums = remember(songs) { MusicRepository.albums(songs) }
    GridScaffold(nav, "Albums") {
        LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(albums, key = { it.id }) { a -> AlbumCard(a) { nav.album(a.id) } }
        }
    }
}

@Composable
fun ArtistsGridScreen(nav: Nav) {
    val songs by MusicRepository.songs.collectAsStateWithLifecycle()
    val artists = remember(songs) { MusicRepository.artists(songs) }
    GridScaffold(nav, "Artists") {
        LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(artists, key = { it.name }) { a -> ArtistCard(a) { nav.artist(a.name) } }
        }
    }
}

@Composable
private fun MissingScreen(nav: Nav) {
    GridScaffold(nav, "") {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Not available", color = MColors.Secondary)
        }
    }
}
