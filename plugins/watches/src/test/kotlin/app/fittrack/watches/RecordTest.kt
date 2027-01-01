package app.fittrack.watches

import app.fittrack.plugin.Metric
import app.fittrack.pluginkit.CodeTest
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.shared.fit.FileType
import app.fittrack.shared.fit.Samples
import app.fittrack.shared.health.WatchStore
import app.fittrack.watches.garmin.FakeWatch
import app.fittrack.watches.huawei.Bands
import app.fittrack.watches.huawei.FakeBand
import app.fittrack.watches.xiaomi.FakeXiaomi
import app.fittrack.watches.zepp.FakeZepp
import app.fittrack.watches.zepp.Samples as ZeppSamples
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.watches.xiaomi.Samples as XiaomiSamples
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/** The conversations in the files, which the app tries out before it installs one, come from the pretend watches. */
class RecordTest {
    @get:Rule val folder = TemporaryFolder()
    private val json = Json { encodeDefaults = false }

    private fun talk(plugin: DevicePlugin, name: String, device: PretendDevice, missing: List<String> = emptyList(), remembered: Map<String, String> = emptyMap(), answers: List<String> = emptyList(), packet: Int = 100, more: Phone.() -> Unit = {}): CodeTest {
        val phone = Phone(plugin, device, WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }), memory = HashMap(remembered), packet = packet, has = { it !in missing }, recording = true, answers = ArrayDeque(answers))
        phone.connect(paired = remembered.isNotEmpty())
        phone.more()
        return CodeTest(name = name, missing = missing, remembered = remembered, steps = phone.steps.toList())
    }

    private fun garmin(p: DevicePlugin) = listOf(
        talk(p, "Copies sleep and heart rate variability", FakeWatch(files = mutableListOf(FileType.SLEEP to Samples.night(), FileType.HRV to Samples.hrv())), listOf("plainIn1", "plainOut1", "plainIn0", "plainOut0")) { sync() },
        talk(p, "An older watch", FakeWatch(multiLink = false, files = mutableListOf(FileType.HRV to Samples.hrv())), (0..4).flatMap { listOf("in$it", "out$it") }) { sync() },
        talk(p, "Live heart rate", FakeWatch().also { watch = it }) { wanted(Metric.HEART_RATE); watch!!.live(6, 3, 141, 48, 255, 255); run(100); wanted() },
        talk(p, "Shows a message and a call", FakeWatch().also { watch = it }) { watch!!.subscribe(); run(1_000); notifications(); watch!!.askAppName("com.whatsapp"); run(1_000) },
    )

    private var watch: FakeWatch? = null

    private fun huawei(p: DevicePlugin) = listOf(
        talk(p, "Copies a day, a night and a run", Bands.full()) { sync(Bands.T0 - 86_400) },
        talk(p, "Shows a message and a call", FakeBand()) { notifications() },
        talk(p, "Newer login", FakeBand(version = 3, support = 2)),
        talk(p, "Not this way", FakeBand(version = 3, support = 4, loginType = 6)),
    )

    private var zepp: FakeZepp? = null

    /** A message that is read on the phone, and a call that is answered. */
    private fun Phone.notifications() {
        notification(PhoneNotification(4, "com.whatsapp", "WhatsApp", "Ana", "Hola", "message", Phone.T0 / 1000))
        notificationGone(4)
        notification(PhoneNotification(5, "com.android.dialer", "Phone", "Ana", "Incoming call", "call", Phone.T0 / 1000))
        notificationGone(5)
    }

    /**
     * Each starts from an earlier pairing: making the phone's own key takes long in a script, and the app plays
     * every test many times before it installs the file. ZeppTest pairs.
     */
    private fun zepp(p: DevicePlugin): List<CodeTest> {
        val paired = HashMap<String, String>()
        Phone(p, FakeZepp(), WatchStore(folder.newFolder(), zone = { ZoneOffset.UTC }), memory = paired, answers = ArrayDeque(listOf(FakeZepp.AUTH_KEY))).apply { connect(); run(60_000) }
        check(paired.containsKey("public"))
        return listOf(
            talk(p, "Takes the auth key", FakeZepp(), answers = listOf(FakeZepp.AUTH_KEY)).let { t -> t.copy(steps = t.steps.take(t.steps.indexOfFirst { it.expect == "paired" } + 1)) },
            talk(p, "Copies a night, a day and a match, then live heart rate", app.fittrack.watches.zepp.Samples.full().also { zepp = it }, remembered = paired) {
                run(30_000); sync(forMs = 120_000); wanted(Metric.HEART_RATE); zepp!!.beat(141); zepp!!.beat(255); run(25_000); wanted()
            },
            talk(p, "Shows a message and a call", FakeZepp(), remembered = paired) { run(30_000); notifications() },
            talk(p, "A key the watch does not know", FakeZepp(authKey = ByteArray(16)), remembered = paired) { run(30_000) },
            talk(p, "Installs its app, shows a workout and takes a tap", FakeZepp(hasApp = false, appChunk = 4096).also { zepp = it }, remembered = paired - "appVersion") {
                run(30_000); zepp!!.openApp(); run(100); workout(ZeppSamples.workout); zepp!!.tap("next_step"); run(100); workout(null)
            },
        )
    }

    private var xiaomi: FakeXiaomi? = null

    private fun xiaomi(p: DevicePlugin): List<CodeTest> {
        val paired = mapOf("authKey" to FakeXiaomi.AUTH_KEY)
        return listOf(
            talk(p, "Takes the auth key and logs in", FakeXiaomi(), answers = listOf(FakeXiaomi.AUTH_KEY), packet = 512) { run(30_000) },
            talk(p, "Copies a day, two nights and a match, then live heart rate", XiaomiSamples.full().also { xiaomi = it }, remembered = paired, packet = 512) {
                run(30_000); sync(forMs = 120_000); wanted(Metric.HEART_RATE); xiaomi!!.beat(141); xiaomi!!.beat(0); run(100); wanted()
            },
            talk(p, "Shows a message and a call", FakeXiaomi(), remembered = paired, packet = 512) { run(30_000); notifications(); run(2_000) },
            talk(p, "An older watch", FakeXiaomi(v2 = false), remembered = paired, packet = 512) { run(30_000) },
            talk(p, "A key the watch does not know", FakeXiaomi(authKey = ByteArray(16)), remembered = paired, packet = 512) { run(30_000) },
        )
    }

    private fun record(folder: String, tests: List<CodeTest>) =
        File(Files.root, "plugins/watches/$folder/tests.json").writeText("[\n" + tests.joinToString(",\n") { json.encodeToString(CodeTest.serializer(), it) } + "\n]\n")

    @Test fun record() {
        assumeTrue(System.getProperty("recordWatchTests") == "true")
        record("garmin", garmin(Files.plugin("garmin-watch")))
        record("huawei", huawei(Files.plugin("huawei-band")))
        record("zepp", zepp(Files.plugin("amazfit-watch")))
        record("xiaomi", xiaomi(Files.plugin("xiaomi-watch")))
    }

    @Test fun `the files keep every rule`() {
        assumeTrue(System.getProperty("recordWatchTests") != "true")
        for (name in listOf("garmin-watch", "huawei-band", "amazfit-watch", "xiaomi-watch")) {
            val started = System.nanoTime()
            val report = PluginConformance.check(Files.plugin(name).pack)
            assertEquals(name, emptyList<String>(), report.failed.flatMap { c -> c.problems.map { "${c.id}: $it" } })
            assertEquals(name, emptyList<String>(), report.advice)
            println("$name checked in ${(System.nanoTime() - started) / 1_000_000} ms")
        }
    }
}
