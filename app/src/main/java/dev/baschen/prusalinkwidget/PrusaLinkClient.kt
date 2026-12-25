package dev.baschen.prusalinkwidget

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Read-only PrusaLink client. It only ever sends GET requests. */
class PrusaLinkClient(private val baseUrl: String, private val apiKey: String) {

    class BadKeyException : IOException("API key rejected")

    data class Response(val status: String, val job: String?)

    @Throws(IOException::class)
    fun fetch(): Response {
        val status = get("/api/v1/status") ?: throw IOException("Empty status")
        return Response(status, get("/api/v1/job"))
    }

    /** Reads the start of a file on the printer, then drops the connection. Null when there is no estimate. */
    @Throws(IOException::class)
    fun fetchFilament(downloadPath: String): FilamentUse? {
        if (!downloadPath.endsWith(".bgc", true) && !downloadPath.endsWith(".bgcode", true)) return null
        return get(URI(null, null, downloadPath, null).rawPath, FilamentUse::read)
    }

    private fun get(path: String): String? = get(path) { stream -> stream.bufferedReader().readText() }

    private fun <T> get(path: String, read: (InputStream) -> T?): T? {
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // Never carry the API key to another host.
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("X-Api-Key", apiKey)
            return when (val code = connection.responseCode) {
                200 -> connection.inputStream.use(read)
                204 -> null
                401, 403 -> throw BadKeyException()
                else -> throw IOException("HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val TIMEOUT_MS = 8_000

        /** Turns what the user typed into a base URL, or null when it is not a usable address. */
        fun normalizeHost(input: String): String? {
            val typed = input.trim()
            val url = runCatching { URL(if ("://" in typed) typed else "http://$typed") }.getOrNull() ?: return null
            val valid = url.protocol in setOf("http", "https") && url.host.isNotEmpty() && typed.none(Char::isWhitespace)
            return if (valid) url.toString().trimEnd('/') else null
        }
    }
}
