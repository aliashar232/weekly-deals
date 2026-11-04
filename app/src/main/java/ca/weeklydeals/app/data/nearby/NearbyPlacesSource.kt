package ca.weeklydeals.app.data.nearby

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Somewhere to look up hospitals and police around a point (backlog 48.3). The app tries the
 * Google Places source first when a Places key is configured, then OpenStreetMap's Overpass API,
 * which needs no key. Implementations throw on any network or format problem; the repository
 * then falls back to the next source and finally to the cached last search.
 */
interface NearbyPlacesSource {
    /** Short name for the "from" line, e.g. "OpenStreetMap". Not translated: it is a brand. */
    val attribution: String

    suspend fun search(center: SearchCenter, radiusMeters: Int): List<NearbyPlace>
}

/** One HTTP POST; a seam so the sources can be tested without a network. */
fun interface HttpTransport {
    /** Returns the response body for a 2xx answer and throws [IOException] for anything else. */
    @Throws(IOException::class)
    fun post(url: String, body: String, headers: Map<String, String>): String
}

/**
 * [HttpTransport] over [HttpURLConnection], the HTTP stack Android already ships, so this
 * feature adds no dependency. Blocking: the sources call it on `Dispatchers.IO`. Nothing about
 * the request or answer is logged.
 */
class UrlConnectionTransport(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 30_000,
    /** Large enough for 60 places with tags; stops a broken server filling memory. */
    private val maxResponseBytes: Int = 2 * 1024 * 1024,
) : HttpTransport {
    override fun post(url: String, body: String, headers: Map<String, String>): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.doOutput = true
            connection.useCaches = false
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val bytes = connection.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    buffer.write(chunk, 0, read)
                    if (buffer.size() > maxResponseBytes) throw IOException("response too large")
                }
                buffer.toByteArray()
            }
            return String(bytes, Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }
}
