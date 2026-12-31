package app.fittrack.plugin.web

import app.fittrack.plugin.tr

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/** Fetches a URL and returns the body. Swapped out in tests. */
fun interface WebGet {
    fun get(url: String): String
}

class WebLookupException(message: String) : Exception(message)

/**
 * The one way plugins go online: every connection names the plugin it is for ([owner]). Only web addresses are
 * opened, never files or other schemes, and the app's [policy] refuses a plugin that did not declare the network,
 * or an address it may not use. Plugin code opens no connection of its own (PluginIsolationTest).
 */
object Network {
    fun interface Policy {
        /** Why [owner] may not open [url], or null when it may. */
        fun refusal(owner: String, url: URI): String?
    }

    /** Set by the app when it starts. Tests leave it open. */
    @Volatile var policy: Policy = Policy { _, _ -> null }

    fun open(owner: String, url: String): HttpURLConnection {
        val uri = try { URI(url.trim()) } catch (_: Exception) { null }
        if (uri == null || uri.scheme?.lowercase() !in WEB || uri.host.isNullOrBlank()) throw WebLookupException(tr("Only web addresses (http or https) can be opened."))
        policy.refusal(owner, uri)?.let { throw WebLookupException(it) }
        return uri.toURL().openConnection() as HttpURLConnection
    }

    private val WEB = setOf("https", "http")
}

/** Plain HttpURLConnection GET with short timeouts, for the free public databases (no keys, no accounts). [owner] is the plugin that asks. */
class DefaultWebGet(private val owner: String, private val what: String = tr("The database")) : WebGet {
    override fun get(url: String): String {
        val c = Network.open(owner, url)
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "KinAttic-Android/1.0")
            val code = c.responseCode
            if (code == 429 || code == 403) throw WebLookupException(tr("Too many lookups for now. Try again in a few minutes."))
            if (code == 404) throw WebLookupException(tr("{0} has moved or is gone (404).", what))
            if (code !in 200..299) throw WebLookupException(tr("{0} answered {1}.", what, code))
            return c.inputStream.use(::readLimited)
        } finally {
            c.disconnect()
        }
    }
}

/** Longest answer that is read. The largest list that comes with the app is about 1 MB. */
private const val MAX_ANSWER = 20 * 1024 * 1024

/** The text of [input]. People can add any address, so one that never ends must not fill the memory. */
fun readLimited(input: InputStream): String {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return out.toString("UTF-8")
        out.write(buffer, 0, n)
        if (out.size() > MAX_ANSWER) throw WebLookupException(tr("The answer is too big to be a list for this search."))
    }
}

/**
 * Keeps whole downloaded indexes (exercise lists, workout repository file lists) on disk so a
 * search after the first one needs no network and stays inside the sources' rate limits.
 */
class WebCache(private val dir: File?, private val maxAgeMs: Long = 7L * 24 * 3600 * 1000, private val clock: () -> Long = System::currentTimeMillis) {
    private val memory = HashMap<String, String>()

    private fun file(key: String) = dir?.let { File(it, key.replace(Regex("[^A-Za-z0-9._-]"), "_")) }

    /** The cached body when it is fresh enough, else [fetch] (falling back to a stale copy when [fetch] fails). */
    @Synchronized
    fun getOrFetch(key: String, fetch: () -> String): String {
        memory[key]?.let { return it }
        val f = file(key)
        if (f != null && f.exists() && clock() - f.lastModified() < maxAgeMs) {
            return f.readText().also { memory[key] = it }
        }
        return try {
            fetch().also { body ->
                memory[key] = body
                f?.let { it.parentFile?.mkdirs(); it.writeText(body) }
            }
        } catch (e: Exception) {
            if (f != null && f.exists()) f.readText().also { memory[key] = it } else throw e
        }
    }
}

/** Loose word matching that ignores case, plurals, punctuation and filler words. */
object TextMatch {
    private val filler = setOf("a", "an", "the", "of", "with", "and", "for", "to", "in", "on", "my", "workout", "zwo")

    fun words(s: String): List<String> =
        s.replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it !in filler }.map(::stem)

    private fun stem(w: String) = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 4 && (w.endsWith("ches") || w.endsWith("shes")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    /** Share of the query's words found in [text], 0..1, plus a little when [text] starts with the first word. */
    fun score(query: String, text: String): Double {
        val q = words(query)
        if (q.isEmpty()) return 0.0
        val n = words(text)
        val hits = q.count { w -> n.any { it == w || (w.length >= 3 && it.startsWith(w)) } }
        val starts = if (n.firstOrNull() == q.first()) 0.05 else 0.0
        return hits.toDouble() / q.size + starts
    }
}
