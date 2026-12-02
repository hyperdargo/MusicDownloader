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

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        askPermissions()
        if (savedInstanceState == null) {
            handleShare(intent)
            Updater.checkInBackground(this)
        }
        setContent {
            AppTheme {
                MainScreen(vm, onOpen = ::openFile)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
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
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }

    private fun openFile(uriString: String) {
        Storage.playableUri(this, Uri.parse(uriString)) { uri ->
            runOnUiThread {
                if (uri == null) {
                    Toast.makeText(this, "Saved in ${Storage.displayPath}", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val i = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "audio/mpeg")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    startActivity(i)
                } catch (_: Exception) {
                    Toast.makeText(this, "No music player found. File is in ${Storage.displayPath}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
