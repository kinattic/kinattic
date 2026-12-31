package app.fittrack.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import app.fittrack.content.LanguagePack
import app.fittrack.plugin.I18n

/**
 * The app language picked under the dashboard cog (Settings). Kept in its own prefs file and
 * applied before anything else starts; changing it restarts the app so every screen, plugin
 * catalog and notification is rebuilt in the new language.
 */
object AppLanguage {
    /** Settings of the app itself, in backups. */
    const val PREFS = "app.settings"
    private const val KEY = "language"

    fun init(context: Context) {
        I18n.choose(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null).orEmpty())
    }

    /**
     * Adds the languages of installed language packs. Call right after ContentLibrary.start and
     * before plugins attach, since they build catalogs with tr(). A chosen pack that was removed
     * falls back to the phone's language.
     */
    fun registerInstalled() {
        I18n.register(runCatching { LanguagePack.installed() }.getOrDefault(emptyList()))
    }

    /** A context whose resources (and Compose pickers) use the app language. */
    fun wrap(base: Context): Context {
        // Only the language: anything else copied here would stay as it is now, such as light or dark.
        val config = Configuration()
        config.setLocale(I18n.locale)
        return base.createConfigurationContext(config)
    }

    /** Saves [tag] ("" = phone default, or a built-in or installed language) and restarts in it. */
    fun change(context: Context, tag: String) {
        if (tag == I18n.chosenTag) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, tag.ifEmpty { null }).commit()
        val intent = Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java))
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }
}
