package app.fittrack.nutrition

import app.fittrack.content.SearchSource
import app.fittrack.content.Sections
import app.fittrack.content.SourceKind
import app.fittrack.content.WebSource
import app.fittrack.content.WebSources
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import app.fittrack.plugin.web.WebCache
import java.io.File

/** Where the free food search looks. The ones it starts with are external-packs/standard/food-sources-standard.json. */
class FoodSources(settings: PluginSettings, private val http: HttpGet = DefaultHttpGet) : WebSources(section, settings) {
    override val kinds = listOf(
        SourceKind(
            OPEN_FOOD_FACTS, "Open Food Facts",
            tr("A site of Open Food Facts. With a country in front, such as de.openfoodfacts.org, it lists what is sold there."), "https://world.openfoodfacts.org",
        ),
        SourceKind(
            USDA, "USDA", tr("The food database of the US Department of Agriculture, or a server that answers the same way."), "https://api.nal.usda.gov/fdc/v1",
            keyPage = "https://api.data.gov/signup/",
        ),
        SourceKind(FILE, tr("Food file"), tr("The address of a .fittrack file with foods, for example on GitHub."), "https://"),
    )

    /** The free search over the sources that are on. Files are kept in [cache] for a week. */
    fun search(cache: File?) = WebFoodSearch(http, cache = WebCache(cache)) { inUse.map { it to keyOf(it.id) } }

    override suspend fun tryOut(source: SearchSource, key: String?): String {
        val search = WebFoodSearch(http) { listOf(source to key) }
        val found = if (source.kind == FILE) search.wholeFile(source.address) else search.search(SAMPLE)
        if (found.isEmpty()) throw WebFoodException(tr("It answered, but without any foods."))
        return if (source.kind == FILE) tr("It works: {0} foods.", found.size) else tr("It works. For \"{0}\" it found {1}.", SAMPLE, found.first().displayName)
    }

    companion object {
        const val OPEN_FOOD_FACTS = "OPEN_FOOD_FACTS"
        const val USDA = "USDA"
        const val FILE = "FILE"
        private const val SAMPLE = "banana"
        val section = WebSource.section(Sections.FOOD_SOURCES, setOf(OPEN_FOOD_FACTS, USDA, FILE))
    }
}
