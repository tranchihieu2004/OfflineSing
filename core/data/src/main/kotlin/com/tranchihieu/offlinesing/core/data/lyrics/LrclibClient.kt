package com.tranchihieu.offlinesing.core.data.lyrics

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val BASE = "https://lrclib.net/api"
private const val USER_AGENT = "OfflineSing/1.0 (https://github.com/tranchihieu2004/OfflineSing)"

/** Finds lyrics on LRCLIB (https://lrclib.net), a public service without a key. */
@Singleton
class LrclibClient @Inject constructor() {

    /**
     * The lyrics that may belong to a song, best first: the exact match by name and length when there is
     * one, then the search. Throws [IOException] when the service cannot be reached.
     */
    suspend fun find(title: String, artist: String, durationSec: Double?): List<LyricsCandidate> =
        withContext(Dispatchers.IO) {
            val exact = if (title.isNotBlank() && artist.isNotBlank()) {
                get(title, artist, durationSec)
            } else {
                null
            }
            val searched = search(title, artist)
            rankCandidates(listOfNotNull(exact) + searched, durationSec)
        }

    /** Matches for a name typed by the listener; the artist and the title may each be left out. */
    suspend fun search(title: String, artist: String): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        val body = call("search", mapOf("track_name" to title.trim(), "artist_name" to artist.trim())) ?: return@withContext emptyList()
        val array = JSONArray(body)
        List(array.length()) { candidate(array.getJSONObject(it)) }
    }

    private fun get(title: String, artist: String, durationSec: Double?): LyricsCandidate? {
        val params = mapOf(
            "track_name" to title.trim(),
            "artist_name" to artist.trim(),
            "duration" to durationSec?.takeIf { it > 0 }?.let { Math.round(it).toString() }.orEmpty(),
        )
        val body = call("get", params) ?: return null
        return candidate(JSONObject(body))
    }

    /** The response body, or null when the service has no match (404). */
    private fun call(path: String, params: Map<String, String>): String? {
        val query = params.filterValues { it.isNotBlank() }
            .entries.joinToString("&") { (name, value) -> "${enc(name)}=${enc(value)}" }
        val connection = URL("$BASE/$path?$query").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "application/json")
            return when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IOException("LRCLIB answered $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/** One record of a response, as [LyricsCandidate]. Absent and null fields are null. */
internal fun candidate(record: JSONObject): LyricsCandidate = LyricsCandidate(
    id = record.optLong("id"),
    title = text(record, "trackName").orEmpty(),
    artist = text(record, "artistName").orEmpty(),
    album = text(record, "albumName"),
    durationSec = record.optDouble("duration", 0.0),
    synced = text(record, "syncedLyrics"),
    plain = text(record, "plainLyrics"),
)

private fun text(record: JSONObject, name: String): String? =
    if (record.isNull(name)) null else record.optString(name).takeIf { it.isNotBlank() }
