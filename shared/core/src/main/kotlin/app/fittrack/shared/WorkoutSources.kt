package app.fittrack.shared

import app.fittrack.plugin.web.DefaultWebGet
import app.fittrack.content.InstalledPack
import app.fittrack.content.SearchSource
import app.fittrack.content.SearchSources
import app.fittrack.content.Sections
import app.fittrack.content.SourceKind
import app.fittrack.content.jsonOf
import app.fittrack.content.typedSection
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import app.fittrack.plugin.web.OpenWorkoutLibrary
import app.fittrack.plugin.web.WebCache
import app.fittrack.plugin.web.WebLookupException
import app.fittrack.plugin.web.WorkoutRepo
import app.fittrack.plugin.web.WorkoutSport
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * A public GitHub repository with Zwift workout files, for the free workout search. The
 * `workoutSources` section holds them, so a file can add a collection.
 */
@Serializable
data class WorkoutSource(
    val id: String,
    val name: String,
    val owner: String,
    val repository: String,
    /** "BIKE" or "RUN"; left out for a collection with both. */
    val sport: WorkoutSport? = null,
    /** Off until the person turns it on: for a collection that gives no license. */
    val startsOff: Boolean = false,
) {
    // Both become part of an address on github.com.
    init { require(owner.matches(plain) && repository.matches(plain) && ".." !in repository) }

    companion object {
        private val plain = Regex("[A-Za-z0-9._-]{1,100}")
        val section = typedSection(Sections.WORKOUT_SOURCES, serializer(), WorkoutSource::id) { s, pack -> s.copy(name = pack.text(s.name)) }
    }
}

/** The collections the workout search of one [sport] looks in, as the settings of its plugin have them. */
/** [owner] is the plugin that searches, for the network (see Network). */
class WorkoutSources(private val sport: WorkoutSport, settings: PluginSettings, owner: String) : SearchSources(WorkoutSource.section, settings) {
    private val http = DefaultWebGet(owner, tr("The workout library"))

    override val kinds = listOf(
        SourceKind(GITHUB, "GitHub", tr("A public GitHub repository with Zwift workout files (.zwo)"), "github.com/"),
    )

    override fun read(pack: InstalledPack) = WorkoutSource.section.read(pack).filter { it.sport == null || it.sport == sport }
        .map { SearchSource(it.id, it.name, GITHUB, "github.com/${it.owner}/${it.repository}", it.startsOff) }

    override fun write(source: SearchSource) = source.address.split('/').let { (_, owner, repository) ->
        jsonOf(
            "id" to JsonPrimitive(source.id), "name" to JsonPrimitive(source.name), "owner" to JsonPrimitive(owner), "repository" to JsonPrimitive(repository),
            // One for both sports stays that way when it is changed; a new one belongs to the tab it was added on.
            "sport" to JsonPrimitive(sport.name).takeIf { WorkoutSource.section.installed.none { it.id == source.id && it.sport == null } },
        )
    }

    override fun address(kind: String, typed: String): String? {
        val (owner, repository) = link.matchEntire(typed.trim())?.destructured ?: return null
        return "github.com/$owner/${repository.removeSuffix(".git")}".takeIf { runCatching { WorkoutSource("x", "x", owner, repository.removeSuffix(".git")) }.isSuccess }
    }

    private fun repo(s: SearchSource) = s.address.split('/').let { (_, owner, repository) -> WorkoutRepo(owner, repository, s.name) }

    override suspend fun tryOut(source: SearchSource, key: String?): String {
        val n = OpenWorkoutLibrary(http) { emptyList() }.count(repo(source))
        if (n == 0) throw WebLookupException(tr("It has no .zwo workout files."))
        return tr("It works: {0} workout files.", n)
    }

    /** The free search over the sources that are on. File lists are kept in [cache] for a week. */
    fun library(cache: File) = OpenWorkoutLibrary(http, cache = WebCache(cache)) {
        inUse.map(::repo).ifEmpty { throw WebLookupException(noneOn()) }
    }

    private companion object {
        const val GITHUB = "GITHUB"
        /** A page inside the repository leads to the repository too. */
        val link = Regex("(?:https?://)?(?:www\\.)?github\\.com/([^/\\s?#]+)/([^/\\s?#]+)(?:[/?#].*)?", RegexOption.IGNORE_CASE)
    }
}
