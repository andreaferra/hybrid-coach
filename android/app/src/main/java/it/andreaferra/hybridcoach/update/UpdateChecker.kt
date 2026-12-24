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
 * Controlla l'ultima release su GitHub. Il repo è pubblico: il token non serve. Se ce n'è uno salvato (dai tempi del
 * repo privato) si prova con quello; se GitHub lo rifiuta (scaduto o revocato → 401) si riprova senza, invece di
 * dare errore.
 */
class UpdateChecker(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun latest(token: String?): ReleaseInfo? = withContext(Dispatchers.IO) {
        val withToken = token?.takeIf { it.isNotBlank() }
        val body = fetch(withToken)
            ?: (if (withToken != null) fetch(null) else null)
            ?: throw IOException("GitHub non raggiungibile o repo non accessibile")
        // GitHub non le ordina per numero di build: si prende quella con il numero più alto
        latestOf(json.decodeFromString<List<GhRelease>>(body).map { it.tag to it.url })
    }

    /** Corpo della risposta, o null se GitHub rifiuta l'accesso (401/403/404). Altri errori: eccezione. */
    private fun fetch(token: String?): String? {
        val request = Request.Builder()
            .url(RELEASES_API)
            .header("Accept", "application/vnd.github+json")
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        return http.newCall(request).execute().use { resp ->
            when {
                resp.code == 401 || resp.code == 403 || resp.code == 404 -> null
                !resp.isSuccessful -> throw IOException("GitHub ha risposto ${resp.code}")
                else -> resp.body?.string().orEmpty()
            }
        }
    }
}

/** Tra coppie (tag, url) sceglie la release con il numero di build più alto. */
fun latestOf(releases: List<Pair<String, String>>): ReleaseInfo? =
    releases.mapNotNull { (tag, url) -> buildNumberFromTag(tag)?.let { ReleaseInfo(it, url) } }.maxByOrNull { it.buildNumber }
