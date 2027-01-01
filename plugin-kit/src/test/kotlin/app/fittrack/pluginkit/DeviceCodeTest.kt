package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorPrecision
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class DeviceCodeTest {
    @Before fun english() = I18n.use(I18n.Language.EN)

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private fun example(name: String) = File(root, "plugins/examples/$name.fittrack").readText()
    private fun refused(script: String): String = assertThrows(CodeException::class.java) { coded(script).onConnect() }.message!!

    @Test fun `code acts on the device in the order it asked`() {
        val memory = HashMap<String, String>()
        val s = coded(
            """
            function onConnect() { device.subscribe("in"); device.write("out", [1, 255], false); device.timer(5); device.remember("k", bytes.hex([10, 11])); }
            function onNotify(from, p) { if (from === "in") { device.sensor("HEART_RATE", p[0]); device.reading(p[1] + settings.code / 10); } }
            """.trimIndent(), memory,
        )
        val (sub, write, timer) = s.onConnect()
        assertEquals(DeviceAction.Subscribe("in", false), sub)
        write as DeviceAction.Write
        assertArrayEquals(byteArrayOf(1, -1), write.bytes)
        assertEquals(false, write.withResponse)
        assertEquals(DeviceAction.Timer(DeviceSession.MIN_TIMER_MS), timer)
        assertEquals("0a0b", memory["k"])
        assertEquals(listOf(DeviceAction.Sensor(Metric.HEART_RATE, 200.0), DeviceAction.Reading(36.7)), s.onNotify("in", byteArrayOf(-56, 36)))
        assertEquals(emptyList<DeviceAction>(), s.onTimer())
    }

    /** Built-in functions of the language run without counting steps, so these would never come back. */
    @Test fun `code that never ends or fills the memory is stopped`() {
        listOf(
            "Array.prototype.indexOf.call({length: 9007199254740991}, 1)", "Array.prototype.reverse.call({length: 9007199254740991})",
            "new Array(4294967295).fill(1)", "'x'.repeat(536870911)", "'x'.padEnd(536870911)", "while (true) {}",
        ).forEach { code ->
            val start = System.nanoTime()
            refused("function onConnect() { $code; }")
            assertTrue("$code took too long", System.nanoTime() - start < 10_000_000_000)
        }
    }

    @Test fun `one device whose code hangs does not hold up another`() {
        val hung = coded("function onConnect() { while (true) {} }")
        assertThrows(CodeException::class.java) { hung.onConnect() }
        assertEquals(1, coded("function onConnect() { device.subscribe('in'); }").onConnect().size)
    }

    /** The made-up heart sensor as a band: worn on the wrist, counts steps, measures only when asked. */
    private fun band(api: Int = 6, test: String = "HEART_RATE") = File(root, "plugin-kit/src/test/resources/older/paired-sensor.fittrack").readText().replaceFirst("\"api\": 3", "\"api\": $api")
        .replace("\"gives\": [\"HEART_RATE\"],", "\"gives\": [\"HEART_RATE\", \"STEPS\"], \"wrist\": true, \"freshSeconds\": 20,")
        .replaceFirst("\"function onPair() {\",", "\"function onWanted(what) { device.write('control', [9, what.indexOf('HEART_RATE') >= 0 ? 1 : 0, what.indexOf('STEPS') >= 0 ? 1 : 0]); }\", \"function onPair() {\",")
        .replaceFirst("\"tests\": [", """"tests": [ { "name": "asked", "steps": [
            { "on": "wanted", "text": "$test" }, { "expect": "write", "at": "control", "hex": "09 01 00" },
            { "on": "wanted" }, { "expect": "write", "at": "control", "hex": "09 00 00" } ] },""")

    @Test fun `a band from a file is told what workouts want`() {
        val pack = ContentPack.parse(band())
        val report = PluginConformance.check(pack)
        assertTrue(report.checks.flatMap { it.problems }.toString(), report.checks.all { it.problems.isEmpty() })
        val p = InstalledPlugins.device(pack, pack.content.getValue("devices").single())
        assertEquals(SensorPrecision.WRIST, p.precision)
        assertEquals(setOf(Metric.HEART_RATE, Metric.STEPS), p.gives)
        val write = p.session(HashMap()).onWanted(setOf(Metric.STEPS)).single() as DeviceAction.Write
        assertArrayEquals(byteArrayOf(9, 0, 1), write.bytes)

        assertTrue(PluginConformance.check(ContentPack.parse(band(test = "POWER"))).checks.flatMap { it.problems }.any { "gives" in it })
        val old = PluginConformance.check(ContentPack.parse(band(api = 5))).checks.flatMap { it.problems }
        assertTrue(old.toString(), old.any { "wrist" in it && "\"api\": 6" in it })
    }

    @Test fun `code reaches nothing but its device`() {
        listOf(
            "java.lang.System.exit(1)", "Packages.java.io.File('/')", "new java.net.URL('http://x')", "getClass()", "importPackage(java.io)", "load('x')",
            "device.getClass().forName('java.lang.Runtime')", "device.write.getClass()", "bytes.hex.constructor.getClassLoader()", "new JavaAdapter()", "XMLHttpRequest()", "require('fs')",
        ).forEach { refused("function onConnect() { $it; }") }
        // Its own tools stay what they are, also between calls.
        val s = coded("function onConnect() { device.reading = 1; device = null; delete bytes.hex; device.reading(bytes.hex([5]).length); }")
        assertEquals(listOf(DeviceAction.Reading(2.0)), s.onConnect())
    }

    @Test fun `code gets nothing but its own device, settings and memory`() {
        // A new way out of the sandbox must be added here on purpose: nothing in this list reaches the network, files,
        // records or another plugin. Watches also get the person's body profile, which the install page names.
        val sensor = setOf(
            "bytes.aesDecrypt", "bytes.aesEncrypt", "bytes.from", "bytes.hex", "bytes.hmacSha256", "bytes.random", "bytes.sha256", "bytes.text",
            "device.ask", "device.bond", "device.button", "device.fail", "device.has", "device.log", "device.now", "device.paired", "device.press", "device.read",
            "device.reading", "device.recall", "device.remember", "device.sensor", "device.subscribe", "device.timer", "device.write",
        )
        val watch = sensor + setOf(
            "bytes.cobs", "bytes.crc16", "bytes.decrypt", "bytes.double", "bytes.encrypt", "bytes.pbkdf2", "bytes.uncobs",
            "device.address", "device.clock", "device.packetSize", "device.person", "device.phone", "device.position", "device.reconnect",
            "files.add", "files.begin", "files.inflate", "files.part", "files.rows", "files.size",
            "watch.act", "watch.app", "watch.appFailed", "watch.appInstalled", "watch.appProgress",
            "watch.battery", "watch.copied", "watch.day", "watch.fit", "watch.isCopied", "watch.minutes", "watch.news", "watch.progress",
            "watch.ready", "watch.sleep", "watch.syncFailed", "watch.synced", "watch.workout",
        )
        fun reach(s: DeviceSession) = s.reach().filterNot { it.startsWith("settings.") }.toSet()
        assertEquals(sensor, reach(coded("function onConnect() {}")))
        assertEquals(watch, reach(coded("function onConnect() {}", device = CodeTests.TestDevice())))
    }

    @Test(timeout = 60_000) fun `code that runs away is stopped`() {
        assertTrue("too long" in refused("function onConnect() { while (true) {} }"))
        assertTrue("too long" in refused("function onConnect() { while (true) { try { while (true) {} } catch (e) {} finally {} } }"))
        refused("function f() { f(); } function onConnect() { f(); }")
        refused("function onConnect() { for (var i = 0; i < 100; i++) device.reading(i); }")
        refused("function onConnect() { var s = 'xxxxxxxxxx'; while (true) s += s; }")
        refused("function onConnect() { var a = []; while (true) a.push(new Array(1000).join('x') + a.length); }")
        refused("function onConnect() { /(a+)+b/.test(new Array(60).join('a')); }")
        refused("function onConnect() { new Array(200000000).join('xxxxxxxxxx'); }")
        refused("function onConnect() { 'x'.repeat(2000000000); }")
    }

    @Test fun `the JavaScript the guide promises works`() {
        val s = coded("const add = (a, b) => a + b;\nlet n = 0;\nfunction onConnect() { for (let i = 0; i < 3; i++) n = add(n, i); device.reading([1, 2, 3].map(x => x * 2).reduce(add, n)); }")
        assertEquals(listOf(DeviceAction.Reading(15.0)), s.onConnect())
    }

    @Test fun `mistakes are named`() {
        assertTrue("line 2" in refused("function onConnect() {\n  nothing(); }"))
        assertTrue("onConnect" in assertThrows(CodeException::class.java) { coded("var a = 1;") }.message!!)
        assertTrue("not in \"gives\"" in refused("function onConnect() { device.sensor('POWER', 1); }"))
        assertTrue("no characteristic" in refused("function onConnect() { device.write('other', [1]); }"))
        assertTrue("0 to 255" in refused("function onConnect() { device.write('out', [256]); }"))
        assertTrue("must be a number" in refused("function onConnect() { device.reading(0 / 0); }"))
    }

    @Test fun `known answers of the crypto`() {
        // FIPS 197 C.1, and SHA-256 and RFC 4231 case 2.
        val s = coded(
            """
            function onConnect() {
              var key = bytes.from("000102030405060708090a0b0c0d0e0f"), plain = bytes.from("00112233445566778899aabbccddeeff");
              var c = bytes.aesEncrypt(key, plain);
              device.remember("aes", bytes.hex(c)); device.remember("back", bytes.hex(bytes.aesDecrypt(key, c)));
              device.remember("sha", bytes.hex(bytes.sha256(bytes.text("abc"))));
              device.remember("hmac", bytes.hex(bytes.hmacSha256(bytes.text("Jefe"), bytes.text("what do ya want for nothing?"))));
              device.remember("random", String(bytes.random(16).length));
            }
            """.trimIndent(),
        )
        s.onConnect()
        assertEquals("69c4e0d86a7b0430d8cdb78070b4c55a", s.memory["aes"])
        assertEquals("00112233445566778899aabbccddeeff", s.memory["back"])
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", s.memory["sha"])
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", s.memory["hmac"])
        assertEquals("16", s.memory["random"])
    }

    @Test fun `code rules refuse`() {
        fun fails(rule: String, name: String, from: String, to: String) {
            val text = example(name)
            assertTrue(from, from in text)
            val r = PluginConformance.check(ContentPack.parse(text.replaceFirst(from, to)))
            assertTrue("$rule for $to, got ${r.failed}", r.failed.any { it.id == rule })
        }
        fails("readable", "renpho-scale", "\"api\": 10", "\"api\": 1")
        fails("readable", "paired-sensor", "\"HEART_RATE\"", "\"BODY_FAT\"")
        fails("code", "renpho-scale", "\"value\": 76.05", "\"value\": 76.5")
        fails("code", "renpho-scale", "946656000", "946656001")
        fails("code", "paired-sensor", "device.paired()", "device.paired(")
    }

    @Test fun `code that trusts its packets is refused`() {
        val careless = example("paired-sensor").replace("else if (p.length === 16 && device.recall(\\\"key\\\"))", "else")
        assertTrue(PluginConformance.check(ContentPack.parse(careless)).failed.any { it.id == "code-safe" })
    }
}
