package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.example.service.MediaStateHolder
import com.example.ui.LyricsViewModel
import com.example.ui.screens.LyricsMainScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  private val viewModel: LyricsViewModel by viewModels()

  private val mediaBroadcastReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent == null) return
      val action = intent.action ?: return
      val artist = intent.getStringExtra("artist")
        ?: intent.getStringExtra("albumArtist")
        ?: intent.getStringExtra("com.spotify.music.extra.ARTIST_NAME")
        ?: ""
      val track = intent.getStringExtra("track")
        ?: intent.getStringExtra("song")
        ?: intent.getStringExtra("title")
        ?: intent.getStringExtra("com.spotify.music.extra.TRACK_NAME")
        ?: ""
      val album = intent.getStringExtra("album")
        ?: intent.getStringExtra("com.spotify.music.extra.ALBUM_NAME")
        ?: ""
      val duration = intent.getLongExtra("duration", 0L)
      val position = intent.getLongExtra("position", 0L)
      val isPlaying = intent.getBooleanExtra("playing", intent.getBooleanExtra("isPlaying", true))

      if (track.isNotEmpty() && (!MediaStateHolder.isExternalAudioSessionActive() || isPlaying)) {
        MediaStateHolder.updateFromNotification(
          title = track,
          artist = artist.trim(),
          album = album,
          position = position,
          isPlaying = isPlaying,
          receivedDuration = duration
        )
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
    )

    val launchIntent = intent
    // Configure Firebase App Check synchronously before any ViewModel or Firestore call runs
    try {
      com.example.firebase.configureAppCheck(applicationContext, launchIntent)
    } catch (_: Throwable) {}

    setContent {
      MyApplicationTheme {
        var showSplash by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }

        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background
        ) {
          if (showSplash) {
            com.example.ui.components.AppSplashScreen(
              onSplashFinished = { showSplash = false }
            )
          } else {
            LyricsMainScreen(viewModel = viewModel)
          }
        }
      }
    }

    window.decorView.post {
      try {
        viewModel
        registerMediaReceiver()
      } catch (_: Throwable) {}
    }

    lifecycleScope.launch(Dispatchers.IO) {
      try {
        com.example.security.CodeIntegrityShield.verifyIntegrity(applicationContext)
        com.example.service.SystemAodSyncManager.init(applicationContext)
        com.example.service.AodLockscreenManager.ensureRegistered(applicationContext)
        com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(applicationContext)
      } catch (_: Throwable) {}
    }
  }

  override fun onResume() {
    super.onResume()
    lifecycleScope.launch(Dispatchers.Default) {
      try {
        com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(applicationContext)
      } catch (_: Throwable) {}
    }
    // When AuraLyrics is opened, revert floating lyrics back to bubble form (even when locked)
    if (MediaStateHolder.isSystemOverlayRunning.value) {
      try {
        val collapseIntent = Intent(this, com.example.service.FloatingOverlayService::class.java).apply {
          action = com.example.service.FloatingOverlayService.ACTION_COLLAPSE_TO_BUBBLE
        }
        startService(collapseIntent)
      } catch (_: Throwable) {}
    }
  }

  private fun registerMediaReceiver() {
    val filter = IntentFilter().apply {
      addAction("com.android.music.metachanged")
      addAction("com.android.music.playstatechanged")
      addAction("com.android.music.playbackcomplete")
      addAction("com.spotify.music.metadatachanged")
      addAction("com.spotify.music.playbackstatechanged")
      addAction("com.htc.music.metachanged")
      addAction("fm.last.android.metachanged")
      addAction("com.sec.android.app.music.metachanged")
      addAction("com.nullsoft.winamp.metachanged")
      addAction("com.amazon.mp3.metachanged")
      addAction("com.miui.player.metachanged")
      addAction("com.real.IMP.metachanged")
      addAction("com.sonyericsson.music.playbackcontrol.ACTION_TRACK_STARTED")
      addAction("com.sonyericsson.music.playbackcontrol.ACTION_PAUSED")
    }

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        registerReceiver(mediaBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
      } else {
        registerReceiver(mediaBroadcastReceiver, filter)
      }
    } catch (e: Exception) {
      // Ignored if security restricts
    }
  }

  override fun onStop() {
    super.onStop()
    com.example.service.SessionStateStorage.flushSnapshotAsync()
  }

  override fun onDestroy() {
    super.onDestroy()
    try {
      unregisterReceiver(mediaBroadcastReceiver)
    } catch (e: Exception) {
      // Receiver may not be registered
    }
  }
}
