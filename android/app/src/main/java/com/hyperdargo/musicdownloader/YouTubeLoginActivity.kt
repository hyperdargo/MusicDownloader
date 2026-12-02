package com.hyperdargo.musicdownloader

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.hyperdargo.musicdownloader.ui.Accent
import com.hyperdargo.musicdownloader.ui.AppTheme
import com.hyperdargo.musicdownloader.ui.Muted

/**
 * Lets the user sign in to YouTube in a WebView, then saves the youtube.com cookies for yt-dlp.
 * Used when a network gets YouTube's "confirm you're not a bot" check.
 */
class YouTubeLoginActivity : ComponentActivity() {

    private var loading by mutableStateOf(true)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            title = { Text("Sign in to YouTube") },
                            navigationIcon = {
                                IconButton(onClick = ::finish) { Icon(Icons.Filled.Close, "Cancel") }
                            },
                            actions = { TextButton(onClick = { saveAndFinish(manual = true) }) { Text("Done", color = Accent) } },
                        )
                    },
                ) { pad ->
                    Column(Modifier.padding(pad).fillMaxSize()) {
                        Text(
                            "Only YouTube cookies are saved, and only on this phone. A spare Google account is safest.",
                            style = MaterialTheme.typography.bodySmall, color = Muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                        AndroidView(factory = { createWebView() }, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        CookieManager.getInstance().setAcceptCookie(true)
        return WebView(this).apply {
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Google refuses sign-in from user agents that say "WebView"; present as Chrome instead.
            settings.userAgentString = WebSettings.getDefaultUserAgent(context)
                .replace("; wv", "")
                .replace(Regex("""Version/\S+\s"""), "")
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    loading = true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loading = false
                    if (isYouTube(url)) saveAndFinish(manual = false)
                }
            }
            loadUrl(SIGN_IN_URL)
        }
    }

    private fun isYouTube(url: String) =
        url.startsWith("https://m.youtube.com") || url.startsWith("https://www.youtube.com")

    /** Saves when signed-in cookies exist. A manual "Done" without them explains what's missing. */
    private fun saveAndFinish(manual: Boolean) {
        CookieManager.getInstance().flush()
        val header = CookieManager.getInstance().getCookie("https://www.youtube.com").orEmpty()
        if (YouTubeCookies.saveFromWebView(this, header)) {
            Toast.makeText(this, "Signed in. YouTube downloads will use this account.", Toast.LENGTH_LONG).show()
            finish()
        } else if (manual) {
            Toast.makeText(this, "Not signed in yet. Finish signing in first.", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val SIGN_IN_URL =
            "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3" +
                "&continue=https%3A%2F%2Fm.youtube.com%2F"
    }
}
