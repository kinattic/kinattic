package app.fittrack.app

import android.util.Log
import app.fittrack.insights.Records
import app.fittrack.insights.UnusedRecords
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * JSON-lines log of every record from every plugin, plus a live, in-memory view (retractions applied) that the
 * dashboard and plugins observe. Loads in the background at startup; writes go through one thread in order. Records
 * are only ever added; [dropUnused] writes the file anew without those nothing can show any more.
 */
class RecordStore(private val file: File) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val io = Executors.newSingleThreadExecutor { Thread(it, "record-store") }
    private val all = ArrayList<Record>()
    /** Added but not in the file yet, oldest first. */
    private val unwritten = ArrayList<Record>()
    /** Lines this version can't read, kept as they are. */
    private var unread: List<String> = emptyList()
    private val _live = MutableStateFlow<List<Record>>(emptyList())
    val live: StateFlow<List<Record>> = _live.asStateFlow()
    private val loadedSignal = CompletableDeferred<Unit>()

    init {
        io.execute {
            val failed = ArrayList<String>()
            val loaded = if (file.exists()) file.useLines { lines ->
                lines.filter { it.isNotBlank() }.mapNotNull { l ->
                    runCatching { json.decodeFromString(Record.serializer(), l) }.getOrElse { failed += l; null }
                }.toList()
            } else emptyList()
            synchronized(all) { unread = failed; all.addAll(0, loaded); publish() }
            loadedSignal.complete(Unit)
        }
    }

    fun append(record: Record) = appendAll(listOf(record))

    /** Several at once, written in one go. */
    fun appendAll(records: List<Record>) {
        if (records.isEmpty()) return
        synchronized(all) { all.addAll(records); unwritten.addAll(records); publish() }
        io.execute(::write)
    }

    private fun write() {
        val new = synchronized(all) { unwritten.toList().also { unwritten.clear() } }
        if (new.isNotEmpty()) file.appendText(new.joinToString("") { line(it) })
    }

    private fun line(r: Record) = json.encodeToString(Record.serializer(), r) + "\n"

    /** Returns once everything appended so far is in the file. */
    suspend fun awaitWritten() = CompletableDeferred<Unit>().also { d -> io.execute { d.complete(Unit) } }.await()

    /** Returns once the records saved earlier are in [live]. */
    suspend fun awaitLoaded() = loadedSignal.await()

    /** False when a workout may be in the log that this version can't read: what belongs to it would look unused. */
    val knowsEveryWorkout: Boolean get() = synchronized(all) { unread.none { "SessionRecord" in it } }

    /**
     * Takes what is not used any more (see [UnusedRecords]) out of the log and its file. Older versions of a day's
     * values come up with every sync of a band, so unless [always] the file is only written again for a deleted
     * workout or once there are [MANY] of them. Returns how many records went.
     */
    suspend fun dropUnused(always: Boolean = false): Int {
        val done = CompletableDeferred<Int>()
        io.execute { done.complete(try { rewrite(always) } catch (e: IOException) { Log.w("records", "Not tidied", e); 0 }) }
        return done.await()
    }

    private fun rewrite(always: Boolean): Int {
        if (!knowsEveryWorkout) return 0
        // So that nothing is lost should writing it anew fail.
        write()
        val before = synchronized(all) { all.toList() }
        val kept = UnusedRecords.drop(before)
        if (kept.size == before.size) return 0
        if (!always && before.size - kept.size < MANY) {
            val still = java.util.IdentityHashMap<Record, Unit>().apply { kept.forEach { put(it, Unit) } }
            if (before.none { (it is SessionRecord || it is SeriesRecord) && it !in still }) return 0
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { out -> unread.forEach { out.append(it).append('\n') }; kept.forEach { out.append(line(it)) } }
        if (!tmp.renameTo(file)) { tmp.delete(); throw IOException("Could not replace ${file.name}") }
        synchronized(all) {
            // Added while this was going on: still in line to be written, after what is in the file now.
            val since = all.subList(before.size, all.size).toList()
            all.clear(); all.addAll(kept); all.addAll(since)
            publish()
        }
        return before.size - kept.size
    }

    /** Sessions that were withdrawn, by a plugin or by the user, and not dropped yet. */
    fun retractedSessions(): List<SessionRecord> = synchronized(all) {
        val ids = all.filterIsInstance<RetractionRecord>().mapTo(HashSet()) { it.recordId }
        val sessions = all.filterIsInstance<SessionRecord>()
        // One that was stored again under a new id was updated, not withdrawn.
        val kept = sessions.filter { it.id !in ids }.mapTo(HashSet()) { it.id.substringBefore('~') }
        sessions.filter { it.id in ids && it.id.substringBefore('~') !in kept }
    }

    private fun publish() { _live.value = Records.live(all.toList()) }

    fun count(): Int = _live.value.size

    private companion object { const val MANY = 500 }
}
