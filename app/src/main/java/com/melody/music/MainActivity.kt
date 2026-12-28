package com.melody.music

import android.app.Application
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.melody.music.data.LibraryStore
import com.melody.music.playback.EqualizerManager
import com.melody.music.playback.PlayerConnection
import com.melody.music.ui.MelodyRoot
import com.melody.music.ui.MelodyTheme

class MelodyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LibraryStore.init(this)
        EqualizerManager.init(this)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        PlayerConnection.connect(applicationContext)
        setContent { MelodyTheme { MelodyRoot() } }
    }
}
