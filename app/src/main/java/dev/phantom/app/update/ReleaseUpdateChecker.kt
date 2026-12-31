package dev.phantom.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal object ReleaseUpdateChecker {
    const val RELEASES_URL = "https://github.com/abismalmx/Phantom/releases/latest"
    private const val API_URL = "https://api.github.com/repos/abismalmx/Phantom/releases/latest"

    // Only compare stable, numeric release tags. Unknown formats must not trigger an alert.
    fun isNewer(tag: String, installed: String): Boolean {
        fun parts(value: String): List<String>? {
            val normalized = value.removePrefix("v")
            if (!normalized.matches(Regex("[0-9]+(\\.[0-9]+)*"))) return null
            return normalized.split('.').map { it.trimStart('0').ifEmpty { "0" } }
        }
        val latest = parts(tag) ?: return false
        val current = parts(installed) ?: return false
        for (i in 0 until maxOf(latest.size, current.size)) {
            val a = latest.getOrElse(i) { "0" }
            val b = current.getOrElse(i) { "0" }
            if (a.length != b.length) return a.length > b.length
            if (a != b) return a > b
        }
        return false
    }

    suspend fun latestNewerThan(installed: String): String? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = URL(API_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Phantom-Android")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val release = JSONObject(body)
            if (release.optBoolean("draft", true) || release.optBoolean("prerelease", true)) return@withContext null
            release.optString("tag_name").takeIf { isNewer(it, installed) }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
