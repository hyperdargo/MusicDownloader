package com.hyperdargo.musicdownloader.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hyperdargo.musicdownloader.YouTubeCookies
import com.hyperdargo.musicdownloader.YouTubeLoginActivity

fun openYouTubeSignIn(ctx: Context) {
    ctx.startActivity(Intent(ctx, YouTubeLoginActivity::class.java))
}

/** Settings section: sign in to YouTube, import a cookies.txt, or sign out. */
@Composable
fun YouTubeSignInSection() {
    val ctx = LocalContext.current
    val signedIn by YouTubeCookies.signedIn.collectAsStateWithLifecycle()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val msg = try {
            YouTubeCookies.import(ctx, uri)
            "Cookies imported. YouTube downloads will use them."
        } catch (e: Exception) {
            e.message ?: "Could not import that file"
        }
        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
    }

    Column {
        Text("YouTube sign-in", style = MaterialTheme.typography.titleSmall, color = Accent)
        Text(
            if (signedIn) "Signed in. Downloads work on networks where YouTube asks to confirm you're not a bot."
            else "Some Wi-Fi networks (cafés, hotels, campuses) make YouTube ask \"confirm you're not a bot\". " +
                "Signing in once fixes that.",
            style = MaterialTheme.typography.bodySmall, color = Muted,
        )
        Row {
            if (signedIn) {
                TextButton(onClick = { YouTubeCookies.clear(ctx) }) { Text("Sign out", color = Danger) }
            } else {
                OutlinedButton(onClick = { openYouTubeSignIn(ctx) }) { Text("Sign in to YouTube", fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { importer.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) }) {
                Text("Import cookies.txt", color = Muted)
            }
        }
    }
}
