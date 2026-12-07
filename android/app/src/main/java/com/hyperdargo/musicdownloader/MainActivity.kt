package com.hyperdargo.musicdownloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.hyperdargo.musicdownloader.ui.AppTheme
import com.hyperdargo.musicdownloader.ui.MainScreen
import com.hyperdargo.musicdownloader.player.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refreshLibrary() }

    /** Set when the media notification is tapped, so the full player opens. */
    private val openPlayer = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        askPermissions()
        openPlayer.value = savedInstanceState?.getBoolean(KEY_PLAYER_OPEN, false) ?: false
        if (savedInstanceState == null) {
            handleShare(intent)
            handlePlayerIntent(intent)
            Updater.checkInBackground(this)
        }
        setContent {
            AppTheme {
                MainScreen(vm, onOpen = ::playInApp, openPlayer = openPlayer)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        PlayerConnection.connect(this)
    }

    override fun onStop() {
        PlayerConnection.release()   // playback continues in PlaybackService
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
        handlePlayerIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_PLAYER_OPEN, openPlayer.value)
        super.onSaveInstanceState(outState)
    }

    private fun handlePlayerIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) openPlayer.value = true
    }

    /** Links shared from the YouTube / Spotify apps. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { vm.runSearch(it) }
        }
    }

    private fun askPermissions() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            // Needed to list songs saved before a reinstall (files we no longer "own").
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.READ_MEDIA_AUDIO)
            else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }

    /** Plays a finished download in the built-in player (works offline). */
    private fun playInApp(uriString: String) {
        Storage.playableUri(this, Uri.parse(uriString)) { uri ->
            runOnUiThread {
                if (uri == null) {
                    Toast.makeText(this, "Saved in ${Storage.displayPath}", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                vm.playDownloaded(uri) {
                    Toast.makeText(this, "Song not found in ${Storage.displayPath}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
        private const val KEY_PLAYER_OPEN = "player_sheet_open"
    }
}
