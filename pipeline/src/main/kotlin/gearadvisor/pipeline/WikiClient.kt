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
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * A polite client for the OSRS Wiki API. Volunteers run the Wiki, so every request is throttled (one per [gapMs]),
 * every response is cached on disk (gzipped) for [maxAge], and 429/5xx answers are retried with back-off.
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
        val file = cacheDir.resolve("$key.json.gz")
        if (!refresh && Files.exists(file) &&
            Duration.between(Files.getLastModifiedTime(file).toInstant(), Instant.now()) < maxAge
        ) return GZIPInputStream(Files.newInputStream(file)).use { String(it.readAllBytes(), UTF_8) }

        val body = fetch("$API?$query")
        Files.createDirectories(cacheDir)
        val tmp = cacheDir.resolve("$key.tmp")
        GZIPOutputStream(Files.newOutputStream(tmp)).use { it.write(body.toByteArray(UTF_8)) }
        Files.move(tmp, file, REPLACE_EXISTING, ATOMIC_MOVE)
        return body
    }

    /**
     * The lead section (everything before the first heading) of each page, 50 pages per request. Redirects are followed;
     * the result is keyed by the title that was asked for. Missing pages are left out.
     */
    fun leads(titles: Collection<String>): Map<String, String> {
        val out = HashMap<String, String>()
        for (chunk in titles.distinct().sorted().chunked(50)) {
            val body = get(
                mapOf(
                    "action" to "query", "format" to "json", "formatversion" to "2", "prop" to "revisions",
                    "rvprop" to "content", "rvslots" to "main", "rvsection" to "0", "redirects" to "1",
                    "titles" to chunk.joinToString("|"),
                )
            )
            val q = Json.parseToJsonElement(body).jsonObject["query"]?.jsonObject ?: continue
            val asked = HashMap<String, String>()   // final title -> title we asked for
            for (key in listOf("normalized", "redirects")) {
                q[key]?.jsonArray?.forEach {
                    val from = it.jsonObject.text("from") ?: return@forEach
                    val to = it.jsonObject.text("to") ?: return@forEach
                    asked[to] = asked[from] ?: from
                }
            }
            q["pages"]?.jsonArray?.forEach { p ->
                val page = p.jsonObject
                val title = page.text("title") ?: return@forEach
                val content = page["revisions"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("slots")?.jsonObject?.get("main")?.jsonObject?.text("content") ?: return@forEach
                out[asked[title] ?: title] = content
            }
        }
        return out
    }

    /** Titles of every main-namespace page matching a Wiki search (CirrusSearch syntax), 500 per request. */
    fun searchTitles(query: String): Set<String> {
        val out = LinkedHashSet<String>()
        var offset = 0
        while (true) {
            val body = get(
                mapOf(
                    "action" to "query", "format" to "json", "formatversion" to "2", "list" to "search", "srsearch" to query,
                    "srnamespace" to "0", "srlimit" to "500", "srprop" to "", "sroffset" to offset.toString(),
                )
            )
            val root = Json.parseToJsonElement(body).jsonObject
            root["query"]?.jsonObject?.get("search")?.jsonArray?.forEach { r -> r.jsonObject.text("title")?.let(out::add) }
            offset = root["continue"]?.jsonObject?.text("sroffset")?.toIntOrNull() ?: return out
        }
    }

    /** The full wikitext of one page, or null when it does not exist. */
    fun wikitext(title: String): String? {
        val body = get(mapOf("action" to "parse", "format" to "json", "formatversion" to "2", "prop" to "wikitext", "page" to title))
        return Json.parseToJsonElement(body).jsonObject["parse"]?.jsonObject?.text("wikitext")
    }

    /** Where each title ends up after normalisation and redirects (50 titles per request). Unchanged titles map to themselves. */
    fun canonical(titles: Collection<String>): Map<String, String> {
        val out = HashMap<String, String>()
        for (chunk in titles.distinct().sorted().chunked(50)) {
            val body = get(
                mapOf("action" to "query", "format" to "json", "formatversion" to "2", "redirects" to "1", "titles" to chunk.joinToString("|"))
            )
            val q = Json.parseToJsonElement(body).jsonObject["query"]?.jsonObject
            val to = HashMap<String, String>()
            for (key in listOf("normalized", "redirects")) {
                q?.get(key)?.jsonArray?.forEach {
                    val f = it.jsonObject.text("from") ?: return@forEach
                    val t = it.jsonObject.text("to") ?: return@forEach
                    to[f] = t
                }
            }
            for (title in chunk) {
                var t = title
                repeat(3) { to[t]?.let { next -> t = next } }
                out[title] = t
            }
        }
        return out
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
