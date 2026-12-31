package app.fittrack.nutrition.android

import androidx.compose.runtime.Composable
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.ui.PluginScreens
import app.fittrack.ui.PluginUiHost

/** The screens of the nutrition plugin, whose records and lists are plain Kotlin in its core. */
class NutritionScreens(private val plugin: NutritionPlugin) : PluginScreens {
    override val pluginId: String get() = NutritionPlugin.ID

    override val tab: @Composable (PluginUiHost) -> Unit = { host ->
        NutritionScreen(
            plugin, onOpenAiSettings = host::openAiSettings,
            addFood = host.wantsNew(NutritionPlugin.ID), onAddOpened = { host.newOpened(NutritionPlugin.ID) },
            hostSettings = { host.tabSwitches(NutritionPlugin.ID) },
        )
    }
}
