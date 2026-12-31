package app.fittrack.pluginkit

/** A session for a loose script with the characteristics "in" and "out". */
internal fun coded(script: String, memory: MutableMap<String, String> = HashMap(), log: (String) -> Unit = {}, device: ConnectedDevice? = null) = DeviceSession(
    CodeSpec(
        find = FindSpec(names = listOf("Test")),
        characteristics = mapOf("in" to CharacteristicSpec("FFF0", "FFF1"), "out" to CharacteristicSpec("FFF0", "FFF2")),
        gives = listOf("HEART_RATE"), script = script.lines(), tests = emptyList(),
    ),
    settings = mapOf("code" to 7.0), memory = memory, now = { 1000L }, log = log, device = device,
)
