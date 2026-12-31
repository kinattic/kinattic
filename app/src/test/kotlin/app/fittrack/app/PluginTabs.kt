package app.fittrack.app

import app.fittrack.shared.android.WeighInPlugin

/** The tabs of the built-in plugins, by the names they are saved under. They are there once the app has started. */
private fun tab(key: String) = Tab.entries.first { it.name == key }

val Tab.Companion.GYM get() = tab("GYM")
val Tab.Companion.CYCLING get() = tab("CYCLING")
val Tab.Companion.RUN get() = tab("RUN")
val Tab.Companion.NUTRITION get() = tab("NUTRITION")
val Tab.Companion.WEIGH get() = tab(WeighInPlugin.TAB.key)
val Tab.Companion.PLANNER get() = tab("PLANNER")
