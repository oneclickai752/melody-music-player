@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.melody.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.melody.music.data.LibraryStore
import com.melody.music.playback.EqualizerManager
import com.melody.music.playback.PlayerConnection
import com.melody.music.playback.SleepTimer
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

// ================================================================ NOW PLAYING

@Composable
fun NowPlayingScreen(nav: Nav, onClose: () -> Unit) {
    val state by PlayerConnection.state.collectAsStateWithLifecycle()
    val song = state.current ?: return
    val liked by LibraryStore.liked.collectAsStateWithLifecycle()
    val sleepEnd by SleepTimer.endsAt.collectAsStateWithLifecycle()
    val sleepEot by SleepTimer.endOfTrack.collectAsStateWithLifecycle()
    val color by rememberArtColor(song.artUri, fallbackColor(song.album))
    val context = LocalContext.current

    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    var position by remember { mutableLongStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(song.id) {
        while (true) {
            position = PlayerConnection.position
            delay(250)
        }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sleepEnd) { while (sleepEnd != null) { now = System.currentTimeMillis(); delay(1000) } }

    val duration = if (state.duration > 0) state.duration else song.duration
    var dragY by remember { mutableFloatStateOf(0f) }
    var artDragX by remember { mutableFloatStateOf(0f) }
    val artScale by androidx.compose.animation.core.animateFloatAsState(
        if (state.isPlaying) 1f else 0.86f, androidx.compose.animation.core.tween(350), label = "artScale"
    )

    Box(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragY.roundToInt()) }
            .background(Brush.verticalGradient(listOf(color, color.darken(0.55f), Color(0xFF121212))))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (dragY > 280f) onClose(); dragY = 0f },
                    onDragCancel = { dragY = 0f }
                ) { _, amount -> dragY = (dragY + amount).coerceAtLeast(0f) }
            }
            .clickable(enabled = false) {}
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            // Top bar
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (state.sourceType.isNotEmpty()) "PLAYING FROM ${state.sourceType}" else "NOW PLAYING",
                        color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, letterSpacing = 1.sp
                    )
                    Text(state.sourceName.ifEmpty { song.album }, color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { showMenu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
            }

            Spacer(Modifier.weight(1f))

            ArtImage(
                song.artUri,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer { translationX = artDragX; scaleX = artScale; scaleY = artScale; alpha = 1f - (abs(artDragX) / 900f).coerceIn(0f, 0.5f) }
                    .shadow(20.dp, RoundedCornerShape(8.dp))
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (artDragX < -160) PlayerConnection.next() else if (artDragX > 160) PlayerConnection.previous()
                                artDragX = 0f
                            },
                            onDragCancel = { artDragX = 0f }
                        ) { _, amount -> artDragX += amount }
                    },
                RoundedCornerShape(8.dp), 110.dp, placeholderKey = song.album
            )

            Spacer(Modifier.weight(1f))

            // Title row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.basicMarquee())
                    Text(song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { onClose(); nav.artist(song.artist) })
                }
                val isLiked = song.id in liked
                IconButton(onClick = {
                    val n = LibraryStore.toggleLike(song.id)
                    toast(context, if (n) "Added to Liked Songs" else "Removed from Liked Songs")
                }) {
                    Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like",
                        tint = if (isLiked) MColors.Green else Color.White, modifier = Modifier.size(28.dp))
                }
            }

            Spacer(Modifier.height(16.dp))
            val shown = scrub?.let { (it * duration).toLong() } ?: position
            SeekBar(
                progress = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onScrub = { scrub = it },
                onSeek = { f -> PlayerConnection.seekTo((f * duration).toLong()); position = (f * duration).toLong(); scrub = null }
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(shown), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(duration), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }

            Spacer(Modifier.height(8.dp))
            // Controls
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                ToggleIcon(Icons.Rounded.Shuffle, state.shuffle, "Shuffle") { PlayerConnection.toggleShuffle() }
                IconButton(onClick = { PlayerConnection.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(44.dp))
                }
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(Color.White).clickable { PlayerConnection.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause",
                        tint = Color.Black, modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = { PlayerConnection.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(44.dp))
                }
                ToggleIcon(
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    state.repeat != Player.REPEAT_MODE_OFF, "Repeat"
                ) { PlayerConnection.cycleRepeat() }
            }

            Spacer(Modifier.height(12.dp))
            // Bottom row
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                val sleepOn = sleepEnd != null || sleepEot
                Row(Modifier.clip(RoundedCornerShape(50)).clickable { showSleep = true }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bedtime, "Sleep timer", tint = if (sleepOn) MColors.Green else Color.White, modifier = Modifier.size(22.dp))
                    if (sleepOn) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (sleepEot) "End of track" else formatTime(((sleepEnd ?: 0L) - now).coerceAtLeast(0)),
                            color = MColors.Green, fontSize = 12.sp
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onClose(); nav.equalizer() }) {
                    Icon(Icons.Rounded.Equalizer, "Equalizer", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = { showQueue = true }) {
                    Icon(Icons.Rounded.QueueMusic, "Queue", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }

        AnimatedVisibility(showQueue, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            QueueScreen { showQueue = false }
        }
    }

    BackHandler(showQueue) { showQueue = false }

    if (showSleep) SleepTimerSheet { showSleep = false }

    if (showMenu) {
        ModalBottomSheet(onDismissRequest = { showMenu = false }, containerColor = MColors.Elevated) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ArtImage(song.artUri, Modifier.size(140.dp), iconSize = 48.dp)
                Spacer(Modifier.height(12.dp))
                Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp))
                Text(song.artist, color = MColors.Secondary, fontSize = 14.sp)
                Spacer(Modifier.height(16.dp))
            }
            SheetItem(Icons.Rounded.PlaylistAdd, "Add to playlist") { showMenu = false; Sheets.addToPlaylist = song }
            SheetItem(Icons.Rounded.QueueMusic, "View queue") { showMenu = false; showQueue = true }
            SheetItem(Icons.Rounded.Bedtime, "Sleep timer") { showMenu = false; showSleep = true }
            SheetItem(Icons.Rounded.Equalizer, "Equalizer") { showMenu = false; onClose(); nav.equalizer() }
            SheetItem(Icons.Rounded.Album, "Go to album") { showMenu = false; onClose(); nav.album(song.albumId) }
            SheetItem(Icons.Rounded.Person, "Go to artist") { showMenu = false; onClose(); nav.artist(song.artist) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, desc: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(8.dp)) {
        Icon(icon, desc, tint = if (active) MColors.Green else Color.White, modifier = Modifier.size(26.dp))
        Box(Modifier.padding(top = 2.dp).size(4.dp).clip(CircleShape).background(if (active) MColors.Green else Color.Transparent))
    }
}

@Composable
fun SeekBar(progress: Float, onScrub: (Float?) -> Unit, onSeek: (Float) -> Unit) {
    var local by remember { mutableStateOf<Float?>(null) }
    val p = local ?: progress
    val onScrubState by rememberUpdatedState(onScrub)
    val onSeekState by rememberUpdatedState(onSeek)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> onSeekState((o.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> local = (o.x / size.width).coerceIn(0f, 1f); onScrubState(local) },
                    onDragEnd = { local?.let { onSeekState(it) }; local = null },
                    onDragCancel = { local = null; onScrubState(null) }
                ) { change, _ ->
                    local = (change.position.x / size.width).coerceIn(0f, 1f)
                    onScrubState(local)
                }
            }
    ) {
        val y = size.height / 2
        val h = 4.dp.toPx()
        drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(Color.White, Offset(0f, y - h / 2), Size(size.width * p, h), CornerRadius(h / 2))
        drawCircle(Color.White, radius = if (local != null) 8.dp.toPx() else 6.dp.toPx(), center = Offset(size.width * p, y))
    }
}

// ================================================================ QUEUE

@Composable
private fun QueueScreen(onClose: () -> Unit) {
    val state by PlayerConnection.state.collectAsStateWithLifecycle()
    val song = state.current ?: return
    val upcoming = remember(state.queueVersion, state.index) { PlayerConnection.upcoming() }
    Column(Modifier.fillMaxSize().background(MColors.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Text("Queue", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).padding(end = 48.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            item {
                Text("Now playing", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp))
            }
            item(key = "now") { SongRow(song, {}, trailing = {}) }
            item {
                Text(
                    if (state.sourceName.isNotEmpty()) "Next from: ${state.sourceName}" else "Next up",
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }
            if (upcoming.isEmpty()) item {
                Text("Nothing queued. Add songs with \"Add to queue\".", color = MColors.Secondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            itemsIndexed(upcoming, key = { pos, it -> "q${it.first}_$pos" }) { _, (index, s) ->
                SongRow(s, { PlayerConnection.skipTo(index) }, trailing = {
                    IconButton(onClick = { PlayerConnection.removeAt(index) }) {
                        Icon(Icons.Rounded.RemoveCircleOutline, "Remove", tint = MColors.Secondary)
                    }
                })
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            ToggleIcon(Icons.Rounded.Shuffle, state.shuffle, "Shuffle") { PlayerConnection.toggleShuffle() }
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White).clickable { PlayerConnection.togglePlay() }, contentAlignment = Alignment.Center) {
                Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(34.dp))
            }
            ToggleIcon(if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                state.repeat != Player.REPEAT_MODE_OFF, "Repeat") { PlayerConnection.cycleRepeat() }
        }
    }
}

// ================================================================ SLEEP TIMER

@Composable
private fun SleepTimerSheet(onDismiss: () -> Unit) {
    val end by SleepTimer.endsAt.collectAsStateWithLifecycle()
    val eot by SleepTimer.endOfTrack.collectAsStateWithLifecycle()
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MColors.Elevated) {
        Text("Sleep timer", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
        listOf(5, 10, 15, 30, 45, 60).forEach { m ->
            Text(if (m == 60) "1 hour" else "$m minutes", color = Color.White, fontSize = 16.sp,
                modifier = Modifier.fillMaxWidth().clickable {
                    SleepTimer.start(m); toast(context, "Your sleep timer is set"); onDismiss()
                }.padding(horizontal = 24.dp, vertical = 14.dp))
        }
        Text("End of track", color = Color.White, fontSize = 16.sp,
            modifier = Modifier.fillMaxWidth().clickable {
                SleepTimer.startEndOfTrack(); toast(context, "Music will stop at the end of this track"); onDismiss()
            }.padding(horizontal = 24.dp, vertical = 14.dp))
        if (end != null || eot) {
            Text("Turn off timer", color = MColors.Green, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().clickable {
                    SleepTimer.cancel(); toast(context, "Sleep timer turned off"); onDismiss()
                }.padding(horizontal = 24.dp, vertical = 14.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ================================================================ EQUALIZER

@Composable
fun EqualizerScreen(nav: Nav) {
    val eq by EqualizerManager.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Text("Equalizer", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (eq.available) Switch(
                checked = eq.enabled, onCheckedChange = { EqualizerManager.setEnabled(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = MColors.Green, checkedThumbColor = Color.White),
                modifier = Modifier.padding(end = 16.dp)
            )
        }
        if (!eq.available) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.Equalizer, null, tint = MColors.Secondary, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(12.dp))
                Text("Start playing a song to use the equalizer.", color = MColors.Secondary, textAlign = TextAlign.Center)
            }
            return@Column
        }
        val alpha = if (eq.enabled) 1f else 0.4f
        Text("Presets", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.graphicsLayer { this.alpha = alpha }) {
            item { Chip("Flat", eq.currentPreset == -1 && eq.bands.all { it.level == 0 }) { if (eq.enabled) EqualizerManager.reset() } }
            itemsIndexed(eq.presets) { i, name -> Chip(name, eq.currentPreset == i) { if (eq.enabled) EqualizerManager.usePreset(i) } }
        }
        Spacer(Modifier.height(24.dp))
        Box(Modifier.padding(horizontal = 16.dp).graphicsLayer { this.alpha = alpha }) {
            EqGraph(eq.bands.map { it.level }, eq.minLevel, eq.maxLevel, eq.enabled) { band, level ->
                EqualizerManager.setBandLevel(band, level)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            eq.bands.forEach { b ->
                Text(if (b.centerHz >= 1000) "${b.centerHz / 1000}kHz" else "${b.centerHz}Hz", color = MColors.Secondary, fontSize = 11.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            eq.bands.forEach { b ->
                Text("%+.1f dB".format(b.level / 100f), color = Color.White.copy(alpha = alpha), fontSize = 11.sp)
            }
        }
        if (eq.bassSupported) {
            Text("Bass boost", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                modifier = Modifier.padding(start = 16.dp, top = 32.dp))
            Slider(
                value = eq.bassStrength.toFloat(), onValueChange = { EqualizerManager.setBass(it.roundToInt()) },
                valueRange = 0f..1000f, enabled = eq.enabled,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = MColors.Green, inactiveTrackColor = MColors.Highlight),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            OutlinedButton(onClick = { EqualizerManager.reset() }, enabled = eq.enabled) {
                Text("Reset", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EqGraph(levels: List<Int>, min: Int, max: Int, enabled: Boolean, onChange: (Int, Int) -> Unit) {
    val onChangeState by rememberUpdatedState(onChange)
    val n = levels.size
    if (n == 0) return
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MColors.Surface)
            .pointerInput(n, min, max, enabled) {
                if (!enabled) return@pointerInput
                val pad = 24.dp.toPx()
                fun bandAt(x: Float): Int {
                    val step = (size.width - 2 * pad) / (n - 1).coerceAtLeast(1)
                    return ((x - pad) / step).roundToInt().coerceIn(0, n - 1)
                }
                fun levelAt(y: Float): Int {
                    val f = 1f - ((y - pad) / (size.height - 2 * pad)).coerceIn(0f, 1f)
                    return (min + f * (max - min)).roundToInt()
                }
                var active = 0
                detectDragGestures(
                    onDragStart = { o -> active = bandAt(o.x); onChangeState(active, levelAt(o.y)) }
                ) { change, _ -> onChangeState(active, levelAt(change.position.y)) }
            }
            .pointerInput(n, min, max, enabled) {
                if (!enabled) return@pointerInput
                val pad = 24.dp.toPx()
                detectTapGestures { o ->
                    val step = (size.width - 2 * pad) / (n - 1).coerceAtLeast(1)
                    val band = ((o.x - pad) / step).roundToInt().coerceIn(0, n - 1)
                    val f = 1f - ((o.y - pad) / (size.height - 2 * pad)).coerceIn(0f, 1f)
                    onChangeState(band, (min + f * (max - min)).roundToInt())
                }
            }
    ) {
        val pad = 24.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        fun x(i: Int) = pad + if (n == 1) w / 2 else w * i / (n - 1)
        fun y(l: Int) = pad + h * (1f - (l - min).toFloat() / (max - min).coerceAtLeast(1))
        // grid
        drawLine(Color.White.copy(alpha = 0.25f), Offset(pad, y(0)), Offset(size.width - pad, y(0)), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
        for (i in 0 until n) drawLine(Color.White.copy(alpha = 0.08f), Offset(x(i), pad), Offset(x(i), size.height - pad), 1.dp.toPx())
        // curve
        val path = Path().apply {
            moveTo(x(0), y(levels[0]))
            for (i in 1 until n) {
                val px = x(i - 1); val py = y(levels[i - 1]); val cx = x(i); val cy = y(levels[i])
                val mid = (px + cx) / 2
                cubicTo(mid, py, mid, cy, cx, cy)
            }
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(x(n - 1), size.height); lineTo(x(0), size.height); close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(MColors.Green.copy(alpha = 0.45f), Color.Transparent)))
        drawPath(path, MColors.Green, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        for (i in 0 until n) {
            drawCircle(Color.White, 8.dp.toPx(), Offset(x(i), y(levels[i])))
            drawCircle(MColors.Green, 4.dp.toPx(), Offset(x(i), y(levels[i])))
        }
    }
}
