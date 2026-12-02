package com.hyperdargo.musicdownloader

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdate(val versionCode: Long, val versionName: String, val apkUrl: String, val size: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState
    data class Downloading(val update: AppUpdate, val progress: Float) : UpdateState
    data class ReadyToInstall(val update: AppUpdate, val apk: File) : UpdateState
    data class Failed(val message: String, val update: AppUpdate?) : UpdateState
}

/**
 * In-app updates from GitHub Releases.
 *
 * The Android workflow publishes releases tagged `android-v1.0.<run>` (versionCode = run number)
 * with one APK per ABI. We pick the newest tag, download the APK that matches this phone,
 * check it is really our app signed with the same key, then hand it to the system installer,
 * which asks the user to confirm.
 */
object Updater {
    private const val REPO = "hyperdargo/MusicDownloader"
    private const val TAG_PREFIX = "android-v"
    private const val CHECK_EVERY_MS = 6L * 3600 * 1000
    private const val MAX_APK_BYTES = 400L * 1024 * 1024
    private val DOWNLOAD_PREFIX = "https://github.com/$REPO/releases/download/$TAG_PREFIX"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    /** Update the user tapped "Later" on; not offered again until the app restarts. */
    private var dismissedCode = -1L

    fun installedVersion(ctx: Context): Pair<Long, String> {
        val info = packageInfo(ctx, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        return code to (info.versionName ?: code.toString())
    }

    /** Called on app start; quiet on failure and at most every few hours. */
    fun checkInBackground(ctx: Context) {
        val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("update_checked", 0) < CHECK_EVERY_MS) return
        check(ctx, manual = false)
    }

    fun check(ctx: Context, manual: Boolean) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch {
            if (manual) _state.value = UpdateState.Checking
            _state.value = try {
                val found = findNewest(app)
                app.getSharedPreferences("app", Context.MODE_PRIVATE).edit()
                    .putLong("update_checked", System.currentTimeMillis()).apply()
                when {
                    found == null -> if (manual) UpdateState.UpToDate else UpdateState.Idle
                    !manual && found.versionCode == dismissedCode -> UpdateState.Idle
                    else -> UpdateState.Available(found)
                }
            } catch (e: Exception) {
                if (manual) UpdateState.Failed("Could not check for updates: ${e.message}", null) else UpdateState.Idle
            }
        }
    }

    fun dismiss() {
        when (val s = _state.value) {
            is UpdateState.Available -> dismissedCode = s.update.versionCode
            is UpdateState.Downloading -> return // finishes on its own; nothing to dismiss mid-download
            else -> {}
        }
        _state.value = UpdateState.Idle
    }

    fun download(ctx: Context, update: AppUpdate) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch {
            _state.value = UpdateState.Downloading(update, 0f)
            _state.value = try {
                val apk = fetchApk(app, update) { p -> _state.value = UpdateState.Downloading(update, p) }
                verify(app, apk, update)
                UpdateState.ReadyToInstall(update, apk)
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: "Update failed", update)
            }
        }
    }

    /** Opens the system installer. Returns false if the user must first allow installs from this app. */
    fun install(ctx: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    // ------------------------------------------------------------------ internals

    private fun findNewest(ctx: Context): AppUpdate? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$REPO/releases?per_page=30")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MusicDownloader-Android-Updater")
            .build()
        val body = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("GitHub returned HTTP ${resp.code}")
            resp.body?.string() ?: error("Empty reply from GitHub")
        }
        val releases = JSONArray(body)
        val abis = Build.SUPPORTED_ABIS.toList()
        var best: AppUpdate? = null
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            val tag = r.optString("tag_name")
            if (!tag.startsWith(TAG_PREFIX) || r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val name = tag.removePrefix(TAG_PREFIX)
            // Tags are android-v1.0.<versionCode>.
            val code = name.substringAfterLast('.').toLongOrNull() ?: continue
            if (best != null && code <= best.versionCode) continue
            val assets = r.optJSONArray("assets") ?: continue
            val apks = (0 until assets.length()).map { assets.getJSONObject(it) }
                .filter { it.optString("name").endsWith(".apk") }
            // Prefer this phone's ABI, then the universal APK.
            val pick = abis.firstNotNullOfOrNull { abi -> apks.firstOrNull { it.optString("name").contains(abi) } }
                ?: apks.firstOrNull { it.optString("name").contains("universal") }
                ?: continue
            best = AppUpdate(code, name, pick.optString("browser_download_url"), pick.optLong("size"))
        }
        val installed = installedVersion(ctx).first
        return best?.takeIf { it.versionCode > installed }
    }

    private fun fetchApk(ctx: Context, update: AppUpdate, onProgress: (Float) -> Unit): File {
        require(update.apkUrl.startsWith(DOWNLOAD_PREFIX) && update.apkUrl.endsWith(".apk")) {
            "Refusing to download an update from an unexpected address"
        }
        require(update.size in 1..MAX_APK_BYTES) { "The update file has an unexpected size" }
        val dir = File(ctx.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, "MusicDownloader-${update.versionName}.apk")
        val req = Request.Builder().url(update.apkUrl).header("User-Agent", "MusicDownloader-Android-Updater").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Download failed: HTTP ${resp.code}")
            val input = resp.body?.byteStream() ?: error("Download failed: empty reply")
            out.outputStream().use { sink ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                var lastPct = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > update.size) error("The update file is larger than GitHub said it would be")
                    sink.write(buf, 0, n)
                    val pct = (total * 100 / update.size).toInt()
                    if (pct != lastPct) { lastPct = pct; onProgress(pct.toFloat()) }
                }
                if (total != update.size) error("The update download was incomplete. Try again.")
            }
        }
        return out
    }

    /** Same package, newer version, same signing key – otherwise Android would refuse it anyway. */
    private fun verify(ctx: Context, apk: File, update: AppUpdate) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = ctx.packageManager.getPackageArchiveInfo(apk.path, flags)
            ?: error("The downloaded update is not a valid app file")
        require(archive.packageName == ctx.packageName) { "The downloaded update is for a different app" }
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode
        else @Suppress("DEPRECATION") archive.versionCode.toLong()
        require(archiveCode >= update.versionCode) { "The downloaded update has an unexpected version" }

        val mine = signerHashes(packageInfo(ctx, flags))
        val theirs = signerHashes(archive)
        // Some Android versions don't report signers for archives; the installer still checks them.
        if (mine.isNotEmpty() && theirs.isNotEmpty() && mine != theirs) {
            error(
                "This update is signed with a different key, so Android can't install it over this copy. " +
                    "Uninstall MusicDownloader, then install version ${update.versionName} from GitHub."
            )
        }
    }

    private fun signerHashes(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            @Suppress("DEPRECATION") info.signatures
        } ?: return emptySet()
        val sha = MessageDigest.getInstance("SHA-256")
        return sigs.map { s -> sha.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private fun packageInfo(ctx: Context, flags: Int): PackageInfo =
        ctx.packageManager.getPackageInfo(ctx.packageName, flags)
}
