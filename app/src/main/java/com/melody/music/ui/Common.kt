@file:OptIn(ExperimentalMaterial3Api::class)

package com.melody.music.ui

import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.melody.music.data.LibraryStore
import com.melody.music.data.Song
import com.melody.music.playback.PlayerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------- Theme

object MColors {
    val Bg = Color(0xFF121212)
    val Surface = Color(0xFF181818)
    val Elevated = Color(0xFF282828)
    val Highlight = Color(0xFF2A2A2A)
    val Green = Color(0xFF1ED760)
    val Secondary = Color(0xFFB3B3B3)
    val Muted = Color(0xFF7A7A7A)
}

@Composable
fun MelodyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = MColors.Green,
            onPrimary = Color.Black,
            secondary = MColors.Green,
            background = MColors.Bg,
            onBackground = Color.White,
            surface = MColors.Bg,
            onSurface = Color.White,
            surfaceVariant = MColors.Elevated,
            onSurfaceVariant = MColors.Secondary,
            surfaceContainer = MColors.Elevated,
            surfaceContainerHigh = MColors.Elevated,
            surfaceContainerHighest = MColors.Elevated,
            surfaceContainerLow = MColors.Surface,
        ),
        content = content
    )
}

// ---------------------------------------------------------------- Helpers

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatTotal(songs: List<Song>): String {
    val min = songs.sumOf { it.duration } / 60000
    return if (min >= 60) "${min / 60} hr ${min % 60} min" else "$min min"
}

fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"

private val fallbackPalette = listOf(
    0xFF8D67AB, 0xFF1E3264, 0xFFE8115B, 0xFF148A08, 0xFFBA5D07, 0xFF503750,
    0xFF0D73EC, 0xFF8C1932, 0xFF477D95, 0xFFAF2896, 0xFF27856A, 0xFF7358FF,
    0xFFE91429, 0xFF056952, 0xFFDC148C, 0xFF509BF5,
).map { Color(it) }

fun fallbackColor(key: String): Color = fallbackPalette[(key.hashCode() and 0x7fffffff) % fallbackPalette.size]

private val colorCache = ConcurrentHashMap<Uri, Int>()

private suspend fun extractColor(context: android.content.Context, uri: Uri): Color? {
    colorCache[uri]?.let { return if (it == 0) null else Color(it) }
    val req = ImageRequest.Builder(context).data(uri).allowHardware(false).size(128).build()
    val result = context.imageLoader.execute(req) as? SuccessResult
    if (result == null) {
        colorCache[uri] = 0
        return null
    }
    val bmp = (result.drawable as? BitmapDrawable)?.bitmap ?: result.drawable.toBitmap()
    val p = Palette.from(bmp).generate()
    val sw = p.darkVibrantSwatch ?: p.vibrantSwatch ?: p.dominantSwatch ?: p.mutedSwatch
    if (sw == null) {
        colorCache[uri] = 0
        return null
    }
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(sw.rgb, hsv)
    hsv[2] = hsv[2].coerceIn(0.25f, 0.62f)
    val argb = android.graphics.Color.HSVToColor(hsv)
    colorCache[uri] = argb
    return Color(argb)
}

/** Dominant colour of the artwork, animated, like Spotify's dynamic backgrounds. */
@Composable
fun rememberArtColor(uri: Uri?, fallback: Color): State<Color> {
    val context = LocalContext.current
    val target by produceState(fallback, uri, fallback) {
        value = (uri?.let { colorCache[it] }?.takeIf { it != 0 }?.let { Color(it) }) ?: fallback
        if (uri != null) value = withContext(Dispatchers.IO) { extractColor(context, uri) } ?: fallback
    }
    return animateColorAsState(target, tween(600), label = "artColor")
}

fun Color.darken(f: Float) = Color(red * f, green * f, blue * f, alpha)

/** Custom cover (if user picked one) else the default artwork. */
@Composable
fun customCover(key: String, default: Uri?): Uri? {
    val covers by LibraryStore.covers.collectAsStateWithLifecycle()
    return covers[key]?.let { Uri.fromFile(File(it)) } ?: default
}

/** Returns a function that opens the system photo picker and saves the chosen image as the cover for [key]. */
@Composable
fun rememberCoverPicker(key: String): () -> Unit {
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) toast(context, if (LibraryStore.setCover(key, uri)) "Cover updated" else "Couldn't use that image")
    }
    return {
        launcher.launch(
            androidx.activity.result.PickVisualMediaRequest(
                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
            )
        )
    }
}

@Composable
fun NewBadge(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(3.dp)).background(MColors.Green).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text("NEW", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Black)
    }
}

fun toast(context: android.content.Context, msg: String) =
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

// ---------------------------------------------------------------- Components

@Composable
fun ArtImage(
    uri: Uri?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(4.dp),
    iconSize: Dp = 24.dp,
    placeholderKey: String = "",
) {
    Box(
        modifier
            .clip(shape)
            .background(
                if (placeholderKey.isEmpty()) Brush.linearGradient(listOf(MColors.Elevated, MColors.Elevated))
                else Brush.linearGradient(listOf(fallbackColor(placeholderKey), fallbackColor(placeholderKey).darken(0.45f)))
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.MusicNote, null,
            tint = if (placeholderKey.isEmpty()) MColors.Muted else Color.White.copy(alpha = 0.8f),
            modifier = Modifier.size(iconSize)
        )
        if (uri != null) {
            AsyncImage(
                model = uri, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
fun LikedArt(modifier: Modifier = Modifier, iconSize: Dp = 24.dp, shape: Shape = RoundedCornerShape(4.dp)) {
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF450AF5), Color(0xFF8E8EE5), Color(0xFFC4EFD9)))),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(iconSize)) }
}

@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArt: Boolean = true,
    number: Int? = null,
    playlistId: Long? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val state by PlayerConnection.state.collectAsStateWithLifecycle()
    val liked by LibraryStore.liked.collectAsStateWithLifecycle()
    val seen by LibraryStore.seen.collectAsStateWithLifecycle()
    val isNew = song.id !in seen && seen.isNotEmpty()
    val isCurrent = state.current?.id == song.id
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (number != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent && state.isPlaying) Icon(Icons.Rounded.GraphicEq, null, tint = MColors.Green, modifier = Modifier.size(18.dp))
                else Text("$number", color = if (isCurrent) MColors.Green else MColors.Secondary, fontSize = 15.sp)
            }
        }
        if (showArt) ArtImage(song.artUri, Modifier.size(50.dp))
        Column(Modifier.weight(1f).padding(start = if (showArt) 12.dp else 4.dp)) {
            Text(
                song.title, color = if (isCurrent) MColors.Green else Color.White, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isNew) {
                    NewBadge()
                    Spacer(Modifier.width(6.dp))
                }
                if (song.id in liked) {
                    Icon(Icons.Rounded.Favorite, null, tint = MColors.Green, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                }
                if (isCurrent && state.isPlaying && number == null) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = MColors.Green, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(song.artist, color = MColors.Secondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) trailing()
        else IconButton(onClick = { Sheets.options = SongOptions(song, playlistId) }) {
            Icon(Icons.Rounded.MoreVert, "More", tint = MColors.Secondary)
        }
    }
}

@Composable
fun GreenPlayButton(playing: Boolean, size: Dp = 56.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MColors.Green).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null,
            tint = Color.Black, modifier = Modifier.size(size * 0.55f)
        )
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) MColors.Green else MColors.Highlight)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(text, color = if (selected) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = MColors.Secondary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onAction))
    }
}

@Composable
fun SheetItem(icon: ImageVector, text: String, tint: Color = MColors.Secondary, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
        Text(text, color = Color.White, fontSize = 16.sp)
    }
}

// ---------------------------------------------------------------- Global sheets

data class SongOptions(val song: Song, val playlistId: Long? = null)

object Sheets {
    var options by mutableStateOf<SongOptions?>(null)
    var addToPlaylist by mutableStateOf<Song?>(null)
    var createPlaylist by mutableStateOf(false)
    var confirmDelete by mutableStateOf<Song?>(null)
    /** Song to add after the new playlist is created. */
    var pendingSong: Song? = null
}

@Composable
fun SheetsHost(nav: Nav, closePlayer: () -> Unit) {
    val context = LocalContext.current
    val liked by LibraryStore.liked.collectAsStateWithLifecycle()
    val playlists by LibraryStore.playlists.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<Song?>(null) }

    fun finishDelete(s: Song) {
        PlayerConnection.removeSongById(s.id)
        toast(context, "Deleted \"${s.title}\"")
        scope.launch { com.melody.music.data.MusicRepository.scan(context) }
    }
    val deleteLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        val s = deleting; deleting = null
        if (s != null && res.resultCode == android.app.Activity.RESULT_OK) {
            if (android.os.Build.VERSION.SDK_INT >= 30) finishDelete(s)
            else try { context.contentResolver.delete(s.uri, null, null); finishDelete(s) } catch (_: Exception) { toast(context, "Couldn't delete") }
        }
    }
    fun startDelete(s: Song) {
        deleting = s
        val cr = context.contentResolver
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                deleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(
                    android.provider.MediaStore.createDeleteRequest(cr, listOf(s.uri)).intentSender).build())
            } else {
                cr.delete(s.uri, null, null); deleting = null; finishDelete(s)
            }
        } catch (e: Exception) {
            if (android.os.Build.VERSION.SDK_INT >= 29 && e is android.app.RecoverableSecurityException) {
                deleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } else { deleting = null; toast(context, "Couldn't delete this song") }
        }
    }

    Sheets.confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { Sheets.confirmDelete = null },
            containerColor = MColors.Elevated,
            title = { Text("Delete song?") },
            text = { Text("\"${s.title}\" will be permanently deleted from your phone.") },
            confirmButton = {
                TextButton(onClick = { Sheets.confirmDelete = null; startDelete(s) }) {
                    Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { Sheets.confirmDelete = null }) { Text("Cancel", color = Color.White) } }
        )
    }

    Sheets.options?.let { opt ->
        val song = opt.song
        ModalBottomSheet(onDismissRequest = { Sheets.options = null }, containerColor = MColors.Elevated) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ArtImage(song.artUri, Modifier.size(52.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = MColors.Secondary, fontSize = 14.sp, maxLines = 1)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.1f), modifier = Modifier.padding(vertical = 8.dp))
            val isLiked = song.id in liked
            SheetItem(
                if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs",
                tint = if (isLiked) MColors.Green else MColors.Secondary
            ) {
                val now = LibraryStore.toggleLike(song.id)
                toast(context, if (now) "Added to Liked Songs" else "Removed from Liked Songs")
                Sheets.options = null
            }
            SheetItem(Icons.Rounded.PlaylistAdd, "Add to playlist") {
                Sheets.options = null; Sheets.addToPlaylist = song
            }
            if (opt.playlistId != null) {
                SheetItem(Icons.Rounded.RemoveCircleOutline, "Remove from this playlist") {
                    LibraryStore.removeFromPlaylist(opt.playlistId, song.id)
                    Sheets.options = null
                }
            }
            SheetItem(Icons.Rounded.QueuePlayNext, "Play next") {
                PlayerConnection.playNext(song); toast(context, "Playing next"); Sheets.options = null
            }
            SheetItem(Icons.Rounded.AddToQueue, "Add to queue") {
                PlayerConnection.addToQueue(song); toast(context, "Added to queue"); Sheets.options = null
            }
            SheetItem(Icons.Rounded.Album, "Go to album") {
                Sheets.options = null; closePlayer(); nav.album(song.albumId)
            }
            SheetItem(Icons.Rounded.Person, "Go to artist") {
                Sheets.options = null; closePlayer(); nav.artist(song.artist)
            }
            if (song.uri.scheme == "content") {
                SheetItem(Icons.Rounded.DeleteOutline, "Delete from device", tint = Color(0xFFFF6B6B)) {
                    Sheets.options = null; Sheets.confirmDelete = song
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    Sheets.addToPlaylist?.let { song ->
        ModalBottomSheet(onDismissRequest = { Sheets.addToPlaylist = null }, containerColor = MColors.Elevated) {
            Text(
                "Add to playlist", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = { Sheets.pendingSong = song; Sheets.addToPlaylist = null; Sheets.createPlaylist = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) { Text("New playlist", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            if (song.id !in liked) LibraryStore.toggleLike(song.id)
                            toast(context, "Added to Liked Songs"); Sheets.addToPlaylist = null
                        }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LikedArt(Modifier.size(52.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("Liked Songs", color = Color.White)
                            Text(songCount(liked.size), color = MColors.Secondary, fontSize = 13.sp)
                        }
                    }
                }
                items(playlists, key = { it.id }) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            val added = LibraryStore.addToPlaylist(p.id, song.id)
                            toast(context, if (added) "Added to ${p.name}" else "Already in ${p.name}")
                            Sheets.addToPlaylist = null
                        }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlaylistArt(p.songIds, p.name, Modifier.size(52.dp), playlistId = p.id)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(p.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(songCount(p.songIds.size), color = MColors.Secondary, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (Sheets.createPlaylist) {
        NameDialog(
            title = "Give your playlist a name",
            initial = "My playlist #${playlists.size + 1}",
            confirm = "Create",
            onDismiss = { Sheets.createPlaylist = false; Sheets.pendingSong = null },
            onConfirm = { name ->
                val id = LibraryStore.createPlaylist(name)
                Sheets.pendingSong?.let { LibraryStore.addToPlaylist(id, it.id); toast(context, "Added to $name") }
                Sheets.pendingSong = null
                Sheets.createPlaylist = false
                nav.playlist(id)
            }
        )
    }
}

@Composable
fun PlaylistArt(songIds: List<Long>, name: String, modifier: Modifier = Modifier, iconSize: Dp = 24.dp, playlistId: Long? = null) {
    val first = songIds.firstNotNullOfOrNull { com.melody.music.data.MusicRepository.song(it) }
    val custom = playlistId?.let { customCover("playlist:$it", null) }
    ArtImage(custom ?: first?.artUri, modifier, iconSize = iconSize, placeholderKey = if (first == null && custom == null) name else "")
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5A5A5A), MColors.Bg))),
            contentAlignment = Alignment.Center
        ) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(32.dp))
                BasicTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(MColors.Green),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
                HorizontalDivider(color = MColors.Secondary, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(40.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancel", color = Color.White, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                        colors = ButtonDefaults.buttonColors(containerColor = MColors.Green, contentColor = Color.Black)
                    ) { Text(confirm, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
