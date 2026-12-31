package app.fittrack.planner

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceNoteTest {
    private class Fake(val text: String, val code: Int = 200) : HttpTransport {
        var url = ""
        var body = JsonObject(emptyMap())
        var calls = 0
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            calls++
            this.url = url
            this.body = Json.parseToJsonElement(body!!).jsonObject
            val reply = """{"candidates":[{"content":{"parts":[{"text":${Json.encodeToString(text)}}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":1000,"candidatesTokenCount":20,"thoughtsTokenCount":80}}"""
            return HttpResponse(code, if (code == 200) reply else """{"error":{"message":"nope"}}""")
        }
    }

    private val note = VoiceNote(byteArrayOf(1, 2, 3), "audio/m4a", 60.0)
    private fun write(f: Fake, limits: UsageLimits = UsageLimits(), language: String? = "German") =
        VoiceNoteWriter(LlmClient(f)).write(VoiceService.GEMINI, note, language, "de", "k", limits, UsageLedger())

    @Test fun `the recording goes to gemini as audio and comes back as text`() {
        val f = Fake("""{"text": " Drei Läufe pro Woche. "}""")
        val r = write(f) as VoiceNoteResult.Success
        assertEquals("Drei Läufe pro Woche.", r.text)
        assertTrue(f.url, f.url.endsWith("/models/gemini-3.8-flash:generateContent"))
        val audio = f.body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["inline_data"]!!.jsonObject
        assertEquals("audio/m4a", audio["mime_type"]!!.jsonPrimitive.content)
        assertEquals("AQID", audio["data"]!!.jsonPrimitive.content)
        assertTrue(f.body["systemInstruction"].toString().contains("German"))
        // 1000 in at $0.75 and 100 out at $3.75 per million.
        assertEquals(0.001125, r.usage.costUsd, 1e-9)
        assertEquals(ProviderId.GEMINI, r.usage.provider)
    }

    @Test fun `silence is blank text, an unreadable answer is a failure that still counts`() {
        assertEquals("", (write(Fake("""{"text": ""}""")) as VoiceNoteResult.Success).text)
        assertEquals(1000L, (write(Fake("sure, here you go")) as VoiceNoteResult.Failure).usage!!.inputTokens)
    }

    @Test fun `spending limits stop it before anything is sent`() {
        val f = Fake("""{"text": "x"}""")
        assertTrue(write(f, UsageLimits(monthlyBudgetUsd = 0.0)) is VoiceNoteResult.Failure)
        assertTrue(write(f, UsageLimits(dailyRequests = 0)) is VoiceNoteResult.Failure)
        assertTrue(write(f, UsageLimits(monthlyBudgetUsd = 0.001)) is VoiceNoteResult.Failure)
        assertEquals(0, f.calls)
    }

    @Test fun `a refused key is explained`() {
        assertTrue((write(Fake("", 403)) as VoiceNoteResult.Failure).message.contains("nope"))
    }

    @Test fun `two minutes cost cents at most`() {
        VoiceService.entries.forEach {
            val cost = VoiceNoteWriter().worstCaseCost(it, VoiceNote(ByteArray(0), "audio/m4a", 120.0))
            assertTrue("$it $cost", cost in 0.01..0.03)
        }
    }

    private class Service(val reply: String) : HttpTransport {
        var url = ""
        var type = ""
        var body = ""
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?) = HttpResponse(200, reply).also { this.url = url; this.body = body!! }
        override fun post(url: String, headers: Map<String, String>, body: ByteArray) =
            HttpResponse(200, reply).also { this.url = url; type = headers.getValue("Content-Type"); this.body = String(body, Charsets.ISO_8859_1) }
    }

    @Test fun `openrouter writes it out with its own speech model and reports the cost`() {
        val f = Service("""{"text":" Drei Läufe. ","usage":{"input_tokens":600,"output_tokens":9,"cost":0.0008}}""")
        val r = VoiceNoteWriter(LlmClient(f)).write(VoiceService.OPENROUTER, note, "German", "de", "k", UsageLimits(), UsageLedger()) as VoiceNoteResult.Success
        assertEquals("Drei Läufe.", r.text)
        assertEquals("https://openrouter.ai/api/v1/audio/transcriptions", f.url)
        val o = Json.parseToJsonElement(f.body).jsonObject
        assertEquals("openai/gpt-4o-mini-transcribe", o["model"]!!.jsonPrimitive.content)
        assertEquals("de", o["language"]!!.jsonPrimitive.content)
        assertEquals("m4a", o["input_audio"]!!.jsonObject["format"]!!.jsonPrimitive.content)
        assertEquals("AQID", o["input_audio"]!!.jsonObject["data"]!!.jsonPrimitive.content)
        assertEquals(0.0008, r.usage.costUsd, 1e-9)
        assertEquals(ProviderId.OPENROUTER, r.usage.provider)
    }

    @Test fun `openai gets the recording as a file`() {
        val f = Service("""{"text":"Leg day"}""")
        val r = VoiceNoteWriter(LlmClient(f)).write(VoiceService.OPENAI, note, null, "en", "k", UsageLimits(), UsageLedger()) as VoiceNoteResult.Success
        assertEquals("Leg day", r.text)
        assertEquals("https://api.openai.com/v1/audio/transcriptions", f.url)
        val boundary = f.type.substringAfter("boundary=")
        assertTrue(f.body, f.body.startsWith("--$boundary\r\n") && f.body.endsWith("\r\n--$boundary--\r\n"))
        assertTrue(f.body.contains("filename=\"voice.m4a\"\r\nContent-Type: audio/m4a\r\n\r\n\u0001\u0002\u0003\r\n"))
        assertTrue(f.body.contains("name=\"model\"\r\n\r\ngpt-transcribe\r\n"))
        assertEquals(0.0045, r.usage.costUsd, 1e-9)
    }

    @Test fun `anthropic takes no recordings`() {
        assertEquals(null, VoiceService.of(ProviderId.ANTHROPIC))
        assertEquals(3, ProviderId.entries.count { VoiceService.of(it) != null })
    }
}
