package com.melody.music.playback

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.melody.music.MainActivity
import com.melody.music.data.LibraryStore
import com.melody.music.data.MusicRepository
import com.melody.music.data.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- Service

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        EqualizerManager.attach(player.audioSessionId)
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioSessionIdChanged(eventTime: AnalyticsListener.EventTime, audioSessionId: Int) {
                EqualizerManager.attach(audioSessionId)
            }
        })
        val intent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(intent)
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> {
                    val resolved = mediaItems.map { item ->
                        val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri
                        if (uri != null) item.buildUpon().setUri(uri).build() else item
                    }.toMutableList()
                    return Futures.immediateFuture(resolved)
                }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        EqualizerManager.release()
        super.onDestroy()
    }
}

// ---------------------------------------------------------------- Controller

data class PlaybackState(
    val current: Song? = null,
    val isPlaying: Boolean = false,
    val duration: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val index: Int = -1,
    val queueVersion: Int = 0,
    val sourceType: String = "",
    val sourceName: String = "",
)

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artUri)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    )
    .build()

object PlayerConnection {
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var queueVersion = 0
    private var sourceType = ""
    private var sourceName = ""
    private val pending = mutableListOf<(MediaController) -> Unit>()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    val position: Long get() = controller?.currentPosition ?: 0L

    fun connect(context: Context) {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            try {
                val c = f.get()
                controller = c
                c.addListener(listener)
                refresh(true)
                pending.forEach { it(c) }
                pending.clear()
            } catch (_: Exception) {
                future = null
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending += block
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val queueChanged = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_REPEAT_MODE_CHANGED,
            )
            refresh(queueChanged)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.mediaId?.toLongOrNull()?.let { LibraryStore.addRecent(it); LibraryStore.markSeen(it) }
            if ((reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) &&
                SleepTimer.consumeEndOfTrack()
            ) {
                controller?.pause()
            }
        }
    }

    private fun songFrom(item: MediaItem): Song {
        val id = item.mediaId.toLongOrNull() ?: -1L
        MusicRepository.song(id)?.let { return it }
        val md = item.mediaMetadata
        return Song(
            id, md.title?.toString() ?: "Unknown", md.artist?.toString() ?: "Unknown artist",
            md.albumTitle?.toString() ?: "", -1, 0,
            item.localConfiguration?.uri ?: android.net.Uri.EMPTY, md.artworkUri, 0
        )
    }

    private fun refresh(queueChanged: Boolean = false) {
        val c = controller ?: return
        if (queueChanged) queueVersion++
        val item = c.currentMediaItem
        _state.value = PlaybackState(
            current = item?.let { songFrom(it) },
            isPlaying = c.isPlaying,
            duration = c.duration.takeIf { it > 0 } ?: 0L,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode,
            index = c.currentMediaItemIndex,
            queueVersion = queueVersion,
            sourceType = sourceType,
            sourceName = sourceName,
        )
    }

    /** Upcoming items as (queue index, song) in play order. */
    fun upcoming(): List<Pair<Int, Song>> {
        val c = controller ?: return emptyList()
        val tl = c.currentTimeline
        val idx = c.currentMediaItemIndex
        if (tl.isEmpty || idx >= tl.windowCount) return emptyList()
        val out = ArrayList<Pair<Int, Song>>()
        var i = tl.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < 300) {
            out += i to songFrom(c.getMediaItemAt(i))
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }

    fun play(songs: List<Song>, index: Int = 0, shuffle: Boolean = false, type: String = "", name: String = "") {
        if (songs.isEmpty()) return
        sourceType = type
        sourceName = name
        withController { c ->
            c.shuffleModeEnabled = shuffle
            val start = if (shuffle && index < 0) songs.indices.random() else index.coerceIn(0, songs.lastIndex)
            c.setMediaItems(songs.map { it.toMediaItem() }, start, 0L)
            c.prepare()
            c.play()
        }
    }

    fun togglePlay() = withController { c ->
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            c.play()
        }
    }

    fun pause() = withController { it.pause() }
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skipTo(index: Int) = withController { it.seekTo(index, 0L); it.play() }
    fun removeSongById(id: Long) = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId == id.toString()) c.removeMediaItem(i)
    }

    fun removeAt(index: Int) = withController { it.removeMediaItem(index) }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun playNext(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) play(listOf(song), name = song.title)
        else c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }

    fun addToQueue(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) play(listOf(song), name = song.title)
        else c.addMediaItem(song.toMediaItem())
    }
}

// ---------------------------------------------------------------- Sleep timer

object SleepTimer {
    private val scope = MainScope()
    private var job: Job? = null

    private val _endsAt = MutableStateFlow<Long?>(null)
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()

    private val _endOfTrack = MutableStateFlow(false)
    val endOfTrack: StateFlow<Boolean> = _endOfTrack.asStateFlow()

    fun start(minutes: Int) {
        cancel()
        val ms = minutes * 60_000L
        _endsAt.value = System.currentTimeMillis() + ms
        job = scope.launch {
            delay(ms)
            PlayerConnection.pause()
            _endsAt.value = null
        }
    }

    fun startEndOfTrack() {
        cancel()
        _endOfTrack.value = true
    }

    fun consumeEndOfTrack(): Boolean {
        if (!_endOfTrack.value) return false
        _endOfTrack.value = false
        return true
    }

    fun cancel() {
        job?.cancel()
        job = null
        _endsAt.value = null
        _endOfTrack.value = false
    }
}

// ---------------------------------------------------------------- Equalizer

data class EqBand(val index: Int, val centerHz: Int, val level: Int)

data class EqState(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val minLevel: Int = -1500,
    val maxLevel: Int = 1500,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val currentPreset: Int = -1,
    val bassStrength: Int = 0,
    val bassSupported: Boolean = false,
)

object EqualizerManager {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private lateinit var prefs: SharedPreferences

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("equalizer", Context.MODE_PRIVATE)
    }

    fun attach(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        release()
        val enabled = prefs.getBoolean("enabled", false)
        try {
            val e = Equalizer(0, sessionId)
            val n = e.numberOfBands.toInt()
            val preset = prefs.getInt("preset", -1)
            val saved = prefs.getString("levels", null)?.split(",")?.mapNotNull { it.toShortOrNull() }
            if (preset >= 0 && preset < e.numberOfPresets) e.usePreset(preset.toShort())
            else if (saved != null && saved.size == n) saved.forEachIndexed { i, l -> e.setBandLevel(i.toShort(), l) }
            e.enabled = enabled
            eq = e
        } catch (_: Throwable) {
            eq = null
        }
        try {
            val b = BassBoost(0, sessionId)
            if (b.strengthSupported) b.setStrength(prefs.getInt("bass", 0).toShort())
            b.enabled = enabled
            bass = b
        } catch (_: Throwable) {
            bass = null
        }
        publish()
    }

    private fun publish() {
        val e = eq
        if (e == null) {
            _state.value = EqState()
            return
        }
        try {
            val range = e.bandLevelRange
            _state.value = EqState(
                available = true,
                enabled = e.enabled,
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                bands = (0 until e.numberOfBands).map {
                    EqBand(it, e.getCenterFreq(it.toShort()) / 1000, e.getBandLevel(it.toShort()).toInt())
                },
                presets = (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()) },
                currentPreset = prefs.getInt("preset", -1),
                bassStrength = prefs.getInt("bass", 0),
                bassSupported = bass?.strengthSupported == true,
            )
        } catch (_: Throwable) {
            _state.value = EqState()
        }
    }

    private fun saveLevels() {
        val e = eq ?: return
        val levels = (0 until e.numberOfBands).joinToString(",") { e.getBandLevel(it.toShort()).toString() }
        prefs.edit().putString("levels", levels).apply()
    }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        try { eq?.enabled = on; bass?.enabled = on } catch (_: Throwable) {}
        publish()
    }

    fun setBandLevel(band: Int, level: Int) {
        val e = eq ?: return
        try {
            e.setBandLevel(band.toShort(), level.toShort())
            prefs.edit().putInt("preset", -1).apply()
            saveLevels()
        } catch (_: Throwable) {}
        publish()
    }

    fun usePreset(index: Int) {
        val e = eq ?: return
        try {
            e.usePreset(index.toShort())
            prefs.edit().putInt("preset", index).apply()
            saveLevels()
        } catch (_: Throwable) {}
        publish()
    }

    fun setBass(strength: Int) {
        prefs.edit().putInt("bass", strength).apply()
        try { bass?.setStrength(strength.toShort()) } catch (_: Throwable) {}
        publish()
    }

    fun reset() {
        val e = eq ?: return
        try {
            for (i in 0 until e.numberOfBands) e.setBandLevel(i.toShort(), 0)
            bass?.setStrength(0)
        } catch (_: Throwable) {}
        prefs.edit().putInt("preset", -1).putInt("bass", 0).apply()
        saveLevels()
        publish()
    }

    fun release() {
        try { eq?.release() } catch (_: Throwable) {}
        try { bass?.release() } catch (_: Throwable) {}
        eq = null
        bass = null
    }
}
