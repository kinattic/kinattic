package app.fittrack.homegym.catalog

import app.fittrack.content.SearchSource
import app.fittrack.content.Sections
import app.fittrack.content.SourceKind
import app.fittrack.content.WebSource
import app.fittrack.content.WebSources
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import app.fittrack.plugin.web.DefaultWebGet
import app.fittrack.plugin.web.WebCache
import app.fittrack.plugin.web.WebGet
import app.fittrack.plugin.web.WebLookupException
import java.io.File

/** Where the free exercise search looks. The ones it starts with are external-packs/standard/exercise-sources-standard.json. */
/** [owner] is the plugin that searches, for the network (see Network). */
class ExerciseSources(settings: PluginSettings, owner: String, private val http: WebGet = DefaultWebGet(owner, tr("The exercise database"))) : WebSources(section, settings) {
    override val kinds = listOf(
        SourceKind(LIST, tr("Exercise list"), tr("The address of a .fittrack file with exercises, or of a list in the format of the Free Exercise DB."), "https://"),
        SourceKind(WGER, "wger", tr("The wger website, or a wger server of your own."), "https://wger.de"),
    )

    /** The free search over the sources that are on. Lists are kept in [cache] for a week. */
    fun search(cache: File) = WebExerciseSearch(http, WebCache(cache)) { inUse }

    override suspend fun tryOut(source: SearchSource, key: String?): String {
        val search = WebExerciseSearch(http) { listOf(source) }
        val found = if (source.kind == LIST) search.wholeList(source.address) else search.search(SAMPLE)
        if (found.isEmpty()) throw WebLookupException(tr("It answered, but without any exercises."))
        return if (source.kind == LIST) tr("It works: {0} exercises.", found.size) else tr("It works. For \"{0}\" it found {1}.", SAMPLE, found.first().exercise.name)
    }

    companion object {
        const val LIST = "LIST"
        const val WGER = "WGER"
        private const val SAMPLE = "squat"
        val section = WebSource.section(Sections.EXERCISE_SOURCES, setOf(LIST, WGER))
    }
}
