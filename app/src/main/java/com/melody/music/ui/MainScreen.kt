package com.melody.music.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.compose.rememberNavController
import com.melody.music.data.LibraryStore
import com.melody.music.data.MusicRepository
import com.melody.music.playback.PlaybackState
import com.melody.music.playback.PlayerConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class Nav(val controller: NavHostController) {
    fun album(id: Long) = controller.navigate("album/$id")
    fun artist(name: String) = controller.navigate("artist/${Uri.encode(name)}")
    fun playlist(id: Long) = controller.navigate("playlist/$id")
    fun liked() = controller.navigate("liked")
    fun recent() = controller.navigate("recent")
    fun recentlyAdded() = controller.navigate("added")
    fun allSongs() = controller.navigate("songs")
    fun albums() = controller.navigate("albums")
    fun artists() = controller.navigate("artists")
    fun equalizer() = controller.navigate("equalizer")
    fun discover(q: String = "") = controller.navigate("discover?q=${Uri.encode(q)}")
    fun onlineItem(id: String) = controller.navigate("online/${Uri.encode(id)}")
    fun back() = controller.popBackStack()
}

private val audioPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun MelodyRoot() {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res[audioPermission] == true ||
                ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
    }
    val perms = remember {
        if (Build.VERSION.SDK_INT >= 33) arrayOf(audioPermission, Manifest.permission.POST_NOTIFICATIONS)
        else if (Build.VERSION.SDK_INT <= 28) arrayOf(audioPermission, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else arrayOf(audioPermission)
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(perms) }
    LaunchedEffect(granted) { if (granted) MusicRepository.scan(context) }
    if (granted) AutoRescan()

    if (!granted) PermissionScreen { launcher.launch(perms) }
    else MainScreen()
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1E3264), MColors.Bg))),
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.GraphicEq, null, tint = MColors.Green, modifier = Modifier.size(84.dp))
            Spacer(Modifier.height(24.dp))
            Text("Millions of songs.\nAll yours. Offline.", color = Color.White, fontSize = 28.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text("Melody needs access to the music on your phone to play it.",
                color = MColors.Secondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onGrant,
                colors = ButtonDefaults.buttonColors(containerColor = MColors.Green, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Allow access", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun MainScreen() {
    val navController = rememberNavController()
    val nav = remember(navController) { Nav(navController) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    val state by PlayerConnection.state.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(MColors.Bg)) {
        Scaffold(
            containerColor = MColors.Bg,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                Column(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.95f))))) {
                    if (state.current != null) MiniPlayer(state) { showPlayer = true }
                    BottomNav(navController)
                }
            }
        ) { pad ->
            NavHost(
                navController, startDestination = "home",
                modifier = Modifier.padding(bottom = pad.calculateBottomPadding()),
                enterTransition = { fadeIn(tween(220)) },
                exitTransition = { fadeOut(tween(180)) },
            ) {
                composable("home") { HomeScreen(nav) }
                composable("search") { SearchScreen(nav) }
                composable("library") { LibraryScreen(nav) }
                composable("album/{id}") { AlbumScreen(nav, it.arguments?.getString("id")?.toLongOrNull() ?: -1) }
                composable("artist/{name}") { ArtistScreen(nav, Uri.decode(it.arguments?.getString("name") ?: "")) }
                composable("playlist/{id}") { PlaylistScreen(nav, it.arguments?.getString("id")?.toLongOrNull() ?: -1) }
                composable("liked") { LikedScreen(nav) }
                composable("recent") { RecentScreen(nav) }
                composable("added") { RecentlyAddedScreen(nav) }
                composable("songs") { AllSongsScreen(nav) }
                composable("albums") { AlbumsGridScreen(nav) }
                composable("artists") { ArtistsGridScreen(nav) }
                composable("equalizer") { EqualizerScreen(nav) }
                composable("discover?q={q}", arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) {
                    DiscoverScreen(nav, Uri.decode(it.arguments?.getString("q") ?: ""))
                }
                composable("online/{id}") { OnlineItemScreen(nav, Uri.decode(it.arguments?.getString("id") ?: "")) }
            }
        }

        AnimatedVisibility(
            visible = showPlayer && state.current != null,
            enter = slideInVertically(tween(320)) { it },
            exit = slideOutVertically(tween(280)) { it },
        ) {
            NowPlayingScreen(nav = nav, onClose = { showPlayer = false })
        }

        SheetsHost(nav) { showPlayer = false }
    }
    BackHandler(showPlayer) { showPlayer = false }
}

private data class Tab(val route: String, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("search", "Search", Icons.Filled.Search, Icons.Outlined.Search),
    Tab("library", "Your Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
)

@Composable
private fun BottomNav(nav: NavHostController) {
    var selected by rememberSaveable { mutableStateOf("home") }
    DisposableEffect(nav) {
        val l = androidx.navigation.NavController.OnDestinationChangedListener { _, dest, _ ->
            if (tabs.any { it.route == dest.route }) selected = dest.route ?: "home"
        }
        nav.addOnDestinationChangedListener(l)
        onDispose { nav.removeOnDestinationChangedListener(l) }
    }
    Row(Modifier.fillMaxWidth().navigationBarsPadding().height(58.dp)) {
        tabs.forEach { t ->
            val sel = selected == t.route
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null
                ) {
                    if (sel) {
                        nav.popBackStack(t.route, inclusive = false)
                    } else nav.navigate(t.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(if (sel) t.selected else t.unselected, t.label,
                    tint = if (sel) Color.White else MColors.Secondary, modifier = Modifier.size(26.dp))
                Spacer(Modifier.height(3.dp))
                Text(t.label, fontSize = 10.sp, color = if (sel) Color.White else MColors.Secondary)
            }
        }
    }
}

@Composable
private fun MiniPlayer(state: PlaybackState, onClick: () -> Unit) {
    val song = state.current ?: return
    val color by rememberArtColor(song.artUri, fallbackColor(song.album))
    val liked by LibraryStore.liked.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(song.id, state.isPlaying, state.duration) {
        while (true) {
            val d = if (state.duration > 0) state.duration else song.duration
            progress = if (d > 0) (PlayerConnection.position.toFloat() / d).coerceIn(0f, 1f) else 0f
            if (!state.isPlaying) break
            delay(500)
        }
    }
    var dragX by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(color.darken(0.8f))
            .clickable(onClick = onClick)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragX < -120) PlayerConnection.next() else if (dragX > 120) PlayerConnection.previous()
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f }
                ) { _, amount -> dragX += amount }
            }
    ) {
        Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtImage(song.artUri, Modifier.size(42.dp))
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(song.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val isLiked = song.id in liked
            IconButton(onClick = {
                val now = LibraryStore.toggleLike(song.id)
                toast(context, if (now) "Added to Liked Songs" else "Removed from Liked Songs")
            }) {
                Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like",
                    tint = if (isLiked) MColors.Green else Color.White)
            }
            IconButton(onClick = { PlayerConnection.togglePlay() }) {
                Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play",
                    tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
        Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp).fillMaxWidth().height(2.dp)
                .clip(RoundedCornerShape(1.dp)).background(Color.White.copy(alpha = 0.25f))
        ) {
            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
        }
    }
    Spacer(Modifier.height(4.dp))
}

/** Re-scans when the app comes back to the foreground and whenever Android's media index changes (new downloads). */
@Composable
private fun AutoRescan() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var job: kotlinx.coroutines.Job? = null
        fun schedule(delayMs: Long) {
            job?.cancel()
            job = scope.launch { delay(delayMs); MusicRepository.scan(context) }
        }
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = schedule(1500)
        }
        context.contentResolver.registerContentObserver(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        val lifecycle = owner.lifecycle
        val l = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) schedule(300)
        }
        lifecycle.addObserver(l)
        onDispose {
            job?.cancel()
            context.contentResolver.unregisterContentObserver(observer)
            lifecycle.removeObserver(l)
        }
    }
}
