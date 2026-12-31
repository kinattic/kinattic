package app.fittrack.planner

import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.AiLookup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AttachmentTest {
    private class Fake(val reply: String) : HttpTransport {
        var body = JsonObject(emptyMap())
        var calls = 0
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            calls++
            this.body = Json.parseToJsonElement(body!!).jsonObject
            return HttpResponse(200, reply)
        }
    }

    private val photo = AiAttachment.image("label.jpg", byteArrayOf(1, 2, 3), 1568, 1176)
    private val pdf = AiAttachment.pdf("plan.pdf", "%PDF-1.7".toByteArray(), 3)
    private val csv = AiAttachment.text("sets.csv", "squat,5x5")
    private val files = listOf(photo, pdf, csv)

    private val claudeReply = """{"content":[{"type":"text","text":"{\"kcal\":1}"}],"stop_reason":"end_turn","usage":{"input_tokens":1,"output_tokens":1}}"""
    private val chatReply = """{"choices":[{"message":{"content":"{\"kcal\":1}"},"finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":1}}"""
    private val geminiReply = """{"candidates":[{"content":{"parts":[{"text":"{\"kcal\":1}"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":1,"candidatesTokenCount":1}}"""

    private fun JsonObject.s(key: String) = this[key]!!.jsonPrimitive.content
    private fun JsonObject.o(key: String) = this[key]!!.jsonObject

    private fun parts(provider: ProviderId, reply: String): List<JsonObject> {
        val f = Fake(reply)
        LlmClient(f).complete(provider, "k", provider.defaultModel, "s", "hi", 3000, LlmClient.Effort.LOW, files = files)
        return if (provider == ProviderId.GEMINI) f.body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray.map { it.jsonObject }
        else f.body["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray.map { it.jsonObject }
    }

    @Test fun `anthropic gets image and document blocks before the text`() {
        val p = parts(ProviderId.ANTHROPIC, claudeReply)
        assertEquals(listOf("image", "document", "text", "text"), p.map { it.s("type") })
        assertEquals("image/jpeg", p[0].o("source").s("media_type"))
        assertEquals("AQID", p[0].o("source").s("data"))
        assertEquals("application/pdf", p[1].o("source").s("media_type"))
        assertTrue(p[2].s("text").contains("sets.csv") && p[2].s("text").contains("squat,5x5"))
        assertEquals("hi", p[3].s("text"))
    }

    @Test fun `openai and openrouter get data urls`() {
        listOf(ProviderId.OPENAI, ProviderId.OPENROUTER).forEach { provider ->
            val p = parts(provider, chatReply)
            assertEquals(listOf("image_url", "file", "text", "text"), p.map { it.s("type") })
            assertEquals("data:image/jpeg;base64,AQID", p[0].o("image_url").s("url"))
            assertEquals("plan.pdf", p[1].o("file").s("filename"))
            assertTrue(p[1].o("file").s("file_data").startsWith("data:application/pdf;base64,"))
        }
    }

    @Test fun `gemini gets inline data`() {
        val p = parts(ProviderId.GEMINI, geminiReply)
        assertEquals("image/jpeg", p[0].o("inline_data").s("mime_type"))
        assertEquals("application/pdf", p[1].o("inline_data").s("mime_type"))
        assertTrue(p[2].s("text").contains("squat,5x5"))
        assertEquals("hi", p[3].s("text"))
    }

    @Test fun `without files the user turn stays plain text`() {
        val f = Fake(claudeReply)
        LlmClient(f).complete(ProviderId.ANTHROPIC, "k", "claude-opus-5-5", "s", "hi", 3000, LlmClient.Effort.LOW)
        assertTrue(f.body["messages"]!!.jsonArray[0].jsonObject["content"] is JsonPrimitive)
    }

    @Test fun `files count towards the worst case cost and the budget`() {
        assertEquals(56L * 42 + 15_000 + Pricing.estimateTokens(csv.text), Pricing.attachmentTokens(files))
        assertEquals(0.006, Pricing.attachmentCost(ProviderId.OPENROUTER, files), 1e-12)
        val planner = Planner()
        val choice = ProviderChoice(ProviderId.ANTHROPIC, "claude-opus-5-5", "k")
        val without = planner.worstCaseCost(choice, "a" to "b", UsageLimits(), emptyMap())
        val with = planner.worstCaseCost(choice, "a" to "b", UsageLimits(), emptyMap(), files)
        assertEquals(Pricing.attachmentTokens(files) * 4.0 / 1e6, with - without, 1e-9)

        val f = Fake(claudeReply)
        val big = listOf(AiAttachment.pdf("book.pdf", ByteArray(1), 50))
        val request = AiLookup("t", "q", "{}", webSearch = false, attachments = big)
        val r = QuickImporter(LlmClient(f)).lookup(request, choice, UsageLimits(monthlyBudgetUsd = 0.9), UsageLedger())
        assertTrue(r is QuickImportResult.Failure)
        assertEquals(0, f.calls)
    }

    @Test fun `quick import works from a photo alone`() {
        val choice = ProviderChoice(ProviderId.OPENROUTER, "anthropic/claude-opus-5-5", "k")
        val f = Fake(chatReply)
        val request = AiLookup("Nutrition facts", "", "{}", attachments = listOf(photo))
        assertTrue(QuickImporter(LlmClient(f)).lookup(request, choice, UsageLimits(), UsageLedger()) is QuickImportResult.Success)
        assertNull("nothing typed to search for", f.body["plugins"])
        assertTrue(f.body["messages"]!!.jsonArray[0].jsonObject.s("content").contains("attached photos or files"))
        assertTrue(QuickImporter(LlmClient(f)).lookup(request.copy(attachments = emptyList()), choice, UsageLimits(), UsageLedger()) is QuickImportResult.Failure)
    }

    @Test fun `plan prompt names the files`() {
        val start = LocalDate.of(2026, 12, 23)
        val user = Prompts.user("", Horizon.WEEK, start, "me", listOf("plan.pdf"))
        assertTrue(user.contains("based on the files I attached"))
        assertTrue(user.contains("1 file(s): plan.pdf"))
        assertFalse(Prompts.user("x", Horizon.WEEK, start, "me").contains("attached"))
    }

    @Test fun `text files are told apart from binary ones, in the encodings phones meet`() {
        assertEquals("Größe;5", AiAttachment.decodeText("Größe;5".toByteArray()))
        assertEquals("Größe;5", AiAttachment.decodeText("Größe;5".toByteArray(charset("windows-1252"))))
        assertEquals("Größe", AiAttachment.decodeText("\uFEFFGröße".toByteArray()))
        assertEquals("Größe", AiAttachment.decodeText("Größe".toByteArray(Charsets.UTF_16)))
        assertNull(AiAttachment.decodeText(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0)))
        assertTrue(AiAttachment.isPdf("%PDF-1.4".toByteArray()))
        assertFalse(AiAttachment.isPdf("PDF".toByteArray()))
    }
}
