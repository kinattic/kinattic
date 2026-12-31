package app.fittrack.app

import android.content.Context
import app.fittrack.ui.Appearance
import app.fittrack.ui.ThemeMode

/** Light, dark or like the phone, picked under the cog on Home. Applies at once; kept next to the language. */
object AppTheme {
    private const val KEY = "theme"

    fun init(context: Context) {
        val saved = prefs(context).getString(KEY, null)
        Appearance.mode = ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
    }

    fun set(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY, mode.name).apply()
        Appearance.mode = mode
    }

    private fun prefs(context: Context) = context.getSharedPreferences(AppLanguage.PREFS, Context.MODE_PRIVATE)
}
