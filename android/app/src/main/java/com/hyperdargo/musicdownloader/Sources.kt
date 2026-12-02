package com.hyperdargo.musicdownloader

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Finding music: YouTube search, YouTube links and Spotify links. */
object Sources {

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private val SPOTIFY_RE =
        Regex("""(?:open\.spotify\.com/(?:intl-[\w-]+/)?|spotify:)(track|album|playlist)[/:]([A-Za-z0-9]+)""")
    private val URL_RE = Regex("""https?://\S+""")

    private val http = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Blocking – call from a background thread. */
    fun resolve(input: String): SearchResult {
        val text = input.trim()
        require(text.isNotEmpty()) { "Type a song name or paste a link" }
        SPOTIFY_RE.find(text)?.let { return spotify(it.groupValues[1], it.groupValues[2]) }
        // Shared text from apps often looks like "Check this out https://youtu.be/xyz"
        URL_RE.find(text)?.let { return youtubeUrl(it.value) }
        return youtubeSearch(text)
    }

    // ------------------------------------------------------------------ YouTube
    private fun ytJson(target: String): JSONObject {
        val ctx = App.instance
        val work = java.io.File(ctx.cacheDir, "search/${System.nanoTime()}")
        try {
            val req = YoutubeDLRequest(target)
                .addOption("--flat-playlist")
                .addOption("-J")
                .addOption("--no-warnings")
            YouTubeCookies.apply(ctx, req, work)
            val res = YoutubeDL.getInstance().execute(req)
            return JSONObject(res.out)
        } finally {
            work.deleteRecursively()
        }
    }

    private fun youtubeSearch(query: String, limit: Int = 25): SearchResult {
        val info = ytJson("ytsearch$limit:$query")
        val tracks = info.optJSONArray("entries").toTracks()
        return SearchResult("Results for “$query”", tracks)
    }

    private fun youtubeUrl(url: String): SearchResult {
        val info = ytJson(url)
        val entries = info.optJSONArray("entries")
        if (entries != null) {
            val name = info.str("title").ifBlank { "Playlist" }
            return SearchResult("Playlist: $name", entries.toTracks(), collection = name)
        }
        val t = entryToTrack(info)
        return SearchResult(info.str("title").ifBlank { "Video" }, listOfNotNull(t))
    }

    private fun JSONArray?.toTracks(): List<Track> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optJSONObject(it)?.let(::entryToTrack) }
    }

    private fun entryToTrack(e: JSONObject): Track? {
        val title = e.str("title")
        if (title.isBlank() || title == "[Private video]" || title == "[Deleted video]") return null
        val id = e.str("id")
        var url = e.str("webpage_url").ifBlank { e.str("url") }
        val isYoutube = e.str("ie_key").contains("Youtube", true) ||
            e.str("extractor").contains("youtube", true) || url.contains("youtu")
        if (!url.startsWith("http") && id.isNotBlank()) url = "https://www.youtube.com/watch?v=$id"
        val thumb = when {
            isYoutube && id.isNotBlank() -> "https://i.ytimg.com/vi/$id/mqdefault.jpg"
            e.str("thumbnail").isNotBlank() -> e.str("thumbnail")
            else -> e.optJSONArray("thumbnails")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.str("url") else null
            }
        }
        val dur = e.optDouble("duration", Double.NaN)
        return Track(
            title = title,
            artist = e.str("channel").ifBlank { e.str("uploader") },
            durationSec = if (dur.isNaN()) null else dur.toInt(),
            url = url,
            thumbnail = thumb,
            source = Source.YOUTUBE,
        )
    }

    // ------------------------------------------------------------------ Spotify
    /** Reads the public Spotify embed page (no login / API key needed). */
    private fun spotify(kind: String, sid: String): SearchResult {
        val req = Request.Builder()
            .url("https://open.spotify.com/embed/$kind/$sid")
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "en")
            .build()
        val html = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Spotify returned HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val m = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: error("Could not read this Spotify link (page format changed?)")
        val entity = findKey(JSONObject(m.groupValues[1]), "entity") as? JSONObject
            ?: error("Spotify item not found – is the link public?")

        val name = clean(entity.str("name").ifBlank { entity.str("title") }).ifBlank { "Spotify" }
        val cover = cover(entity)

        if (kind == "track") {
            val artistsArr = entity.optJSONArray("artists")
            var artists = if (artistsArr != null)
                (0 until artistsArr.length()).joinToString(", ") { clean(artistsArr.optJSONObject(it)?.str("name") ?: "") }
            else ""
            if (artists.isBlank()) artists = clean(entity.str("subtitle"))
            val dur = entity.optLong("duration", 0)
            val t = Track(name, artists, if (dur > 0) (dur / 1000).toInt() else null,
                thumbnail = cover, source = Source.SPOTIFY)
            return SearchResult("Spotify track: $name", listOf(t))
        }

        val list = entity.optJSONArray("trackList") ?: JSONArray()
        val tracks = (0 until list.length()).mapNotNull { i ->
            val it = list.optJSONObject(i) ?: return@mapNotNull null
            val title = clean(it.str("title"))
            if (title.isBlank()) return@mapNotNull null
            val dur = it.optLong("duration", 0)
            Track(
                title = title,
                artist = clean(it.str("subtitle")),
                durationSec = if (dur > 0) (dur / 1000).toInt() else null,
                thumbnail = cover,
                album = if (kind == "album") name else null,
                source = Source.SPOTIFY,
            )
        }
        return SearchResult("Spotify $kind: $name", tracks, collection = name)
    }

    private fun cover(entity: JSONObject): String? {
        val sources = entity.optJSONObject("coverArt")?.optJSONArray("sources")
            ?: entity.optJSONObject("visualIdentity")?.optJSONArray("image")
            ?: return null
        val imgs = (0 until sources.length()).mapNotNull { sources.optJSONObject(it) }
            .sortedBy { it.optInt("maxWidth", it.optInt("width", 0)) }
        return (imgs.firstOrNull { it.optInt("maxWidth", it.optInt("width", 0)) >= 64 } ?: imgs.firstOrNull())
            ?.str("url")
    }

    private fun findKey(obj: Any?, key: String): Any? {
        when (obj) {
            is JSONObject -> {
                if (obj.has(key) && !obj.isNull(key)) return obj.get(key)
                for (k in obj.keys()) findKey(obj.opt(k), key)?.let { return it }
            }
            is JSONArray -> for (i in 0 until obj.length()) findKey(obj.opt(i), key)?.let { return it }
        }
        return null
    }

    private fun clean(s: String) = s.replace(' ', ' ').replace(Regex("\\s+"), " ").trim()
}

/** optString that returns "" instead of "null" for JSON null. */
internal fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
