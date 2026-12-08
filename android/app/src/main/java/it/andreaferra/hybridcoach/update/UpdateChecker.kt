package it.andreaferra.hybridcoach.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

const val RELEASES_PAGE = "https://github.com/andreaferra/hybrid-coach/releases"
private const val RELEASES_API = "https://api.github.com/repos/andreaferra/hybrid-coach/releases?per_page=30"

data class ReleaseInfo(val buildNumber: Int, val url: String)

@Serializable
private data class GhRelease(@SerialName("tag_name") val tag: String, @SerialName("html_url") val url: String)

/** Numero di build da un tag "build-12"; null se il tag ha un altro formato. */
fun buildNumberFromTag(tag: String): Int? = tag.removePrefix("build-").toIntOrNull()

/**
 * Controlla l'ultima release su GitHub. Il repo è privato: serve un token personale
 * (fine-grained, sola lettura "Contents" sul repo hybrid-coach), salvato cifrato.
 */
class UpdateChecker(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun latest(token: String): ReleaseInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASES_API)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()
        http.newCall(request).execute().use { resp ->
            if (resp.code == 401 || resp.code == 404) throw IOException("Token GitHub non valido o senza accesso al repo")
            if (!resp.isSuccessful) throw IOException("GitHub ha risposto ${resp.code}")
            // GitHub non le ordina per numero di build: si prende quella con il numero più alto
            latestOf(json.decodeFromString<List<GhRelease>>(resp.body?.string().orEmpty()).map { it.tag to it.url })
        }
    }
}

/** Tra coppie (tag, url) sceglie la release con il numero di build più alto. */
fun latestOf(releases: List<Pair<String, String>>): ReleaseInfo? =
    releases.mapNotNull { (tag, url) -> buildNumberFromTag(tag)?.let { ReleaseInfo(it, url) } }.maxByOrNull { it.buildNumber }
