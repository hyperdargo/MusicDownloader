package com.hyperdargo.musicdownloader

import android.content.Context
import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * YouTube cookies for yt-dlp.
 *
 * On some networks (cafés, hotels, campus Wi-Fi, VPNs) YouTube refuses anonymous requests with
 * "Sign in to confirm you're not a bot". Passing the cookies of a signed-in YouTube session to
 * yt-dlp gets past that check. The cookies stay in the app's private storage.
 */
object YouTubeCookies {

    private const val FILE_NAME = "youtube-cookies.txt"
    private const val MAX_IMPORT_BYTES = 1_000_000
    private const val WEBVIEW_COOKIE_LIFETIME_SEC = 180L * 24 * 3600

    /** Cookie names that only exist when someone is signed in to YouTube. */
    private val SIGNED_IN_NAMES = setOf("SAPISID", "__Secure-3PAPISID", "__Secure-3PSID", "SID", "LOGIN_INFO")

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn

    fun init(ctx: Context) {
        _signedIn.value = file(ctx).isFile
    }

    // noBackupFilesDir: session cookies must never end up in a cloud backup.
    private fun file(ctx: Context) = File(ctx.noBackupFilesDir, FILE_NAME)

    /**
     * Adds `--cookies` to a request when cookies are saved. yt-dlp writes its cookie jar back to
     * that file when it exits, and up to three downloads run at once, so each process gets its own
     * copy in [workDir] instead of sharing the saved file.
     */
    fun apply(ctx: Context, req: YoutubeDLRequest, workDir: File): YoutubeDLRequest {
        val saved = file(ctx)
        if (!saved.isFile) return req
        workDir.mkdirs()
        val copy = File(workDir, FILE_NAME)
        saved.copyTo(copy, overwrite = true)
        return req.addOption("--cookies", copy.absolutePath)
    }

    /** Builds a Netscape cookies.txt from a WebView `Cookie:` header for youtube.com. */
    fun saveFromWebView(ctx: Context, cookieHeader: String): Boolean {
        val pairs = cookieHeader.split(";")
            .mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
            }
        if (pairs.none { it.first in SIGNED_IN_NAMES }) return false
        // WebView does not expose expiry dates, so give each cookie a fixed lifetime.
        val expires = System.currentTimeMillis() / 1000 + WEBVIEW_COOKIE_LIFETIME_SEC
        val text = buildString {
            append("# Netscape HTTP Cookie File\n")
            pairs.forEach { (name, value) ->
                append(".youtube.com\tTRUE\t/\tTRUE\t$expires\t$name\t$value\n")
            }
        }
        write(ctx, text)
        return true
    }

    /** Imports a cookies.txt exported from a desktop browser. Throws with a readable message. */
    fun import(ctx: Context, uri: Uri) {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
            // InputStream.readNBytes needs API 33; read at most one byte past the limit by hand.
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (out.size() <= MAX_IMPORT_BYTES) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: error("Could not open that file")
        require(bytes.size <= MAX_IMPORT_BYTES) { "That file is too large to be a cookies.txt" }
        val youtubeLines = String(bytes).lineSequence()
            .map { it.removePrefix("#HttpOnly_") }
            .filter { line -> line.split('\t').let { it.size == 7 && it[0].endsWith("youtube.com") } }
            .toList()
        require(youtubeLines.isNotEmpty()) {
            "No youtube.com cookies found. Export cookies.txt (Netscape format) while signed in to YouTube."
        }
        require(youtubeLines.any { it.split('\t')[5] in SIGNED_IN_NAMES }) {
            "These cookies are not from a signed-in YouTube session. Sign in to YouTube and export again."
        }
        write(ctx, "# Netscape HTTP Cookie File\n" + youtubeLines.joinToString("\n") + "\n")
    }

    fun clear(ctx: Context) {
        file(ctx).delete()
        _signedIn.value = false
    }

    private fun write(ctx: Context, text: String) {
        val tmp = File(ctx.noBackupFilesDir, "$FILE_NAME.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file(ctx))) {
            file(ctx).writeText(text)
            tmp.delete()
        }
        _signedIn.value = true
    }

    // ------------------------------------------------------------------ errors

    private val BOT_CHECK = listOf("confirm you", "not a bot", "--cookies", "sign in to confirm")

    fun isBotCheck(message: String?): Boolean =
        message != null && BOT_CHECK.any { message.contains(it, ignoreCase = true) }

    /** Turns a yt-dlp failure into one short line for the UI. */
    fun friendlyError(e: Throwable): String {
        val raw = e.message ?: e.javaClass.simpleName
        if (isBotCheck(raw)) {
            return if (_signedIn.value) {
                "YouTube is still blocking this network. Sign in again in Settings, or try mobile data."
            } else {
                "YouTube is blocking this network (\"confirm you're not a bot\"). " +
                    "Sign in to YouTube in Settings, or switch to mobile data."
            }
        }
        return raw.lineSequence().firstOrNull { it.contains("ERROR") }?.removePrefix("ERROR: ")
            ?: raw
    }
}
