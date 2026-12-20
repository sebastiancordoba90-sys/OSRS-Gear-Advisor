package gearadvisor.pipeline

import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.zip.GZIPInputStream

/**
 * A polite client for the OSRS Wiki API. Volunteers run the Wiki, so every request is throttled (one per [gapMs]),
 * every response is cached on disk for [maxAge], and 429/5xx answers are retried with back-off.
 */
class WikiClient(
    private val cacheDir: Path,
    private val maxAge: Duration = Duration.ofDays(7),
    private val refresh: Boolean = false,
    private val gapMs: Long = 1_500,
) {
    companion object {
        const val API = "https://oldschool.runescape.wiki/api.php"

        // The Wiki asks for a descriptive User-Agent. It deliberately carries no personal or contact details.
        const val USER_AGENT = "osrs-gear-advisor/0.1 (personal RuneLite plugin data refresh)"
    }

    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()
    private var lastRequestAt = 0L

    /** Network requests made by this client (cache hits are free). */
    var requests = 0
        private set

    fun get(params: Map<String, String>): String {
        val query = params.entries.sortedBy { it.key }.joinToString("&") { enc(it.key) + "=" + enc(it.value) }
        val key = sha1(query)
        val file = cacheDir.resolve("$key.json")
        if (!refresh && Files.exists(file) &&
            Duration.between(Files.getLastModifiedTime(file).toInstant(), Instant.now()) < maxAge
        ) return Files.readString(file)

        val body = fetch("$API?$query")
        Files.createDirectories(cacheDir)
        val tmp = cacheDir.resolve("$key.tmp")
        Files.writeString(tmp, body)
        Files.move(tmp, file, REPLACE_EXISTING, ATOMIC_MOVE)
        return body
    }

    private fun fetch(url: String): String {
        var backoffMs = 5_000L
        repeat(5) {
            val idle = gapMs - (System.currentTimeMillis() - lastRequestAt)
            if (idle > 0) Thread.sleep(idle)
            lastRequestAt = System.currentTimeMillis()
            requests++
            val req = HttpRequest.newBuilder(URI(url))
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", USER_AGENT)
                .header("Accept-Encoding", "gzip")
                .GET().build()
            val res = http.send(req, HttpResponse.BodyHandlers.ofInputStream())
            val body = decode(res)
            when {
                res.statusCode() == 200 -> return body
                res.statusCode() == 429 || res.statusCode() >= 500 -> {
                    val retryAfter = res.headers().firstValue("Retry-After").map { it.toLongOrNull() }.orElse(null)
                    Thread.sleep(retryAfter?.times(1_000) ?: backoffMs)
                    backoffMs *= 2
                }
                else -> error("Wiki answered HTTP ${res.statusCode()} for $url")
            }
        }
        error("Wiki kept refusing after 5 tries: $url")
    }

    private fun decode(res: HttpResponse<InputStream>): String {
        val gz = res.headers().firstValue("Content-Encoding").orElse("").equals("gzip", ignoreCase = true)
        val stream = if (gz) GZIPInputStream(res.body()) else res.body()
        return stream.use { String(it.readAllBytes(), UTF_8) }
    }

    private fun enc(s: String) = URLEncoder.encode(s, UTF_8)

    private fun sha1(s: String) =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray(UTF_8)).joinToString("") { "%02x".format(it) }
}
