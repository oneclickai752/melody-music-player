package com.melody.music.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melody.music.data.ArchiveApi
import com.melody.music.data.DlState
import com.melody.music.data.Downloader
import com.melody.music.data.OnlineItem
import com.melody.music.data.OnlineTrack
import com.melody.music.data.Song
import com.melody.music.playback.PlayerConnection
import kotlinx.coroutines.launch

private val genres = listOf(
    "Jazz" to Color(0xFF8D67AB), "Rock" to Color(0xFFE8115B), "Electronic" to Color(0xFF1E3264),
    "Classical" to Color(0xFFBA5D07), "Ambient" to Color(0xFF477D95), "Folk" to Color(0xFF148A08),
    "Myanmar" to Color(0xFFE91429), "Burmese" to Color(0xFF148A08), "Hip hop" to Color(0xFFAF2896), "Piano" to Color(0xFF509BF5), "Lo-fi" to Color(0xFF7358FF),
    "Blues" to Color(0xFF056952), "Metal" to Color(0xFF8C1932), "Acoustic" to Color(0xFFDC148C),
)

@Composable
fun DiscoverScreen(nav: Nav, initialQuery: String) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<OnlineItem>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var openOnly by rememberSaveable { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    fun search(q: String) {
        if (q.isBlank()) return
        focus.clearFocus()
        scope.launch {
            loading = true; error = null
            try { results = ArchiveApi.search(q, openOnly) } catch (e: Exception) {
                results = null; error = "Couldn't reach the music library. Check your internet connection and try again."
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (initialQuery.isNotBlank()) search(initialQuery) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Text("Free music", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(6.dp))
                .background(Color.White).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = Color.Black, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Artist, song, genre or mood", color = Color(0xFF535353), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(Color.Black),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search(query) }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = Color.Black,
                modifier = Modifier.clickable { query = ""; results = null; error = null })
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Free licence only", openOnly) { openOnly = true; if (query.isNotBlank()) search(query) }
            Chip("All Internet Archive", !openOnly) { openOnly = false; if (query.isNotBlank()) search(query) }
        }
        Text(
            if (openOnly) "Creative Commons / public-domain music only, so it is legal to download and keep."
            else "Everything on the Internet Archive. Licences vary, so only keep music you are allowed to have.",
            color = MColors.Secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(6.dp))

        val res = results
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MColors.Green)
            }
            error != null -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.WifiOff, null, tint = MColors.Secondary, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text(error!!, color = MColors.Secondary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button({ search(query) }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                    Text("Try again", fontWeight = FontWeight.Bold)
                }
            }
            res == null -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item { Text("Browse genres", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp)) }
                items(genres.chunked(2)) { row ->
                    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (g, c) ->
                            Box(
                                Modifier.weight(1f).height(80.dp).clip(RoundedCornerShape(8.dp))
                                    .background(Brush.linearGradient(listOf(c, c.darken(0.55f))))
                                    .clickable { query = g; search(g) }.padding(14.dp)
                            ) { Text(g, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
            res.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No free music found for \"$query\"", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Try a genre like jazz, piano or ambient.", color = MColors.Secondary, textAlign = TextAlign.Center)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(res, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.onlineItem(item.id) }.padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtImage(Uri.parse(item.artUrl), Modifier.size(60.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(item.title, color = Color.White, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(item.creator.ifBlank { "Various artists" }, color = MColors.Secondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = MColors.Secondary)
                    }
                }
            }
        }
    }
}

private fun OnlineTrack.toSong(): Song = Song(
    id = -(url.hashCode().toLong() and 0x7fffffffL) - 1,
    title = title, artist = artist, album = album, albumId = -1, duration = durationMs,
    uri = Uri.parse(url), artUri = Uri.parse(artUrl), dateAdded = 0
)

@Composable
fun OnlineItemScreen(nav: Nav, id: String) {
    val item = ArchiveApi.cache[id]
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<OnlineTrack>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val dl by Downloader.states.collectAsStateWithLifecycle()
    val state by PlayerConnection.state.collectAsStateWithLifecycle()
    val title = item?.title ?: id
    val creator = item?.creator ?: ""
    val art = Uri.parse("https://archive.org/services/img/$id")
    val color by rememberArtColor(art, fallbackColor(title))

    LaunchedEffect(id) {
        try { tracks = ArchiveApi.tracks(id, title, creator) } catch (e: Exception) { failed = true; tracks = emptyList() }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(color, color.darken(0.5f), MColors.Bg)))
                        .statusBarsPadding().padding(top = 56.dp, start = 16.dp, end = 16.dp),
                ) {
                    ArtImage(art, Modifier.align(Alignment.CenterHorizontally).size(200.dp), iconSize = 70.dp, placeholderKey = title)
                    Spacer(Modifier.height(16.dp))
                    Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(creator.ifBlank { "Various artists" }, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
                    Text("Free • Creative Commons / public domain", color = MColors.Green, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            item {
                val list = tracks
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val started = list.orEmpty().count { dl.containsKey(it.url) }
                    val finished = list.orEmpty().count { dl[it.url]?.done == true }
                    Text(
                        when {
                            list == null -> "Loading…"
                            started > 0 -> "${songCount(list.size)} • $finished/$started downloaded"
                            else -> songCount(list.size)
                        }, color = MColors.Secondary, modifier = Modifier.weight(1f)
                    )
                    if (!list.isNullOrEmpty()) {
                        OutlinedButton(onClick = {
                            list.forEach { Downloader.enqueue(context, it) }
                            toast(context, "Downloading ${list.size} songs…")
                        }) {
                            Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download all", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (tracks == null) item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MColors.Green) }
            }
            if (tracks?.isEmpty() == true) item {
                Text(if (failed) "Couldn't load tracks. Check your connection." else "No MP3 tracks in this collection.",
                    color = MColors.Secondary, modifier = Modifier.padding(24.dp))
            }
            val list = tracks.orEmpty()
            itemsIndexed(list, key = { _, t -> t.file }) { i, t ->
                val song = t.toSong()
                val isCurrent = state.current?.id == song.id
                Row(
                    Modifier.fillMaxWidth().clickable {
                        PlayerConnection.play(list.map { it.toSong() }, i, false, "ALBUM", title)
                    }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(28.dp)) {
                        if (isCurrent && state.isPlaying) Icon(Icons.Rounded.GraphicEq, null, tint = MColors.Green, modifier = Modifier.size(18.dp))
                        else Text("${i + 1}", color = if (isCurrent) MColors.Green else MColors.Secondary, fontSize = 15.sp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = if (isCurrent) MColors.Green else Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val stx = dl[t.url]
                        if (stx != null) Text(
                            when {
                                stx.done -> "Downloaded ✓ saved in Music/Melody"
                                stx.failed -> "Download failed. Tap to retry"
                                stx.percent >= 0 -> "Downloading… ${stx.percent}%"
                                else -> "Starting download…"
                            },
                            color = if (stx.failed) Color(0xFFFF6B6B) else MColors.Green, fontSize = 13.sp
                        ) else Text(
                            buildString {
                                if (t.durationMs > 0) append(formatTime(t.durationMs))
                                if (t.sizeBytes > 0) { if (isNotEmpty()) append(" • "); append("%.1f MB".format(t.sizeBytes / 1048576.0)) }
                            },
                            color = MColors.Secondary, fontSize = 13.sp
                        )
                    }
                    val st = dl[t.url]
                    Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable {
                        if (st == null || st.failed) { Downloader.enqueue(context, t); toast(context, "Downloading… saved to Music/Melody") }
                    }, contentAlignment = Alignment.Center) {
                        when {
                            st == null -> Icon(Icons.Rounded.Download, "Download", tint = Color.White)
                            st.done -> Icon(Icons.Rounded.CheckCircle, "Downloaded", tint = MColors.Green)
                            st.failed -> Icon(Icons.Rounded.ErrorOutline, "Retry", tint = Color(0xFFFF6B6B))
                            st.percent < 0 -> CircularProgressIndicator(color = MColors.Green, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                            else -> {
                                CircularProgressIndicator(progress = { st.percent / 100f }, color = MColors.Green,
                                    trackColor = Color.White.copy(alpha = 0.2f), strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                                Text("${st.percent}", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.statusBarsPadding().height(52.dp)) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.padding(start = 4.dp).align(Alignment.CenterStart)) {
                Box(Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            }
        }
    }
}
