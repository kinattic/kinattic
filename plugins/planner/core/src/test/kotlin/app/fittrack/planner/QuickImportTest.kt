package app.fittrack.planner

import app.fittrack.plugin.AiLookup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickImportTest {
    /** Replies in order; records each request body. */
    private class Script(vararg val replies: HttpResponse) : HttpTransport {
        val bodies = mutableListOf<JsonObject>()
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            bodies += Json.parseToJsonElement(body!!).jsonObject
            return replies[bodies.size - 1]
        }
    }

    private val request = AiLookup(task = "Nutrition facts", query = "Quest bar", replyShape = """{"name":"","kcal":0}""")
    private val choice = ProviderChoice(ProviderId.ANTHROPIC, "claude-opus-5-5", "k")
    private val limits = UsageLimits()

    @Test fun `anthropic lookup searches the web and counts searches in the cost`() {
        val reply = """{"content":[{"type":"text","text":"Let me check."},{"type":"server_tool_use","id":"s1","name":"web_search","input":{"query":"quest bar"}},
            {"type":"web_search_tool_result","tool_use_id":"s1","content":[]},{"type":"text","text":"{\"name\":\"Quest bar\",\"kcal\":350}"}],
            "stop_reason":"end_turn","usage":{"input_tokens":1000,"output_tokens":100,"server_tool_use":{"web_search_requests":2}}}"""
        val t = Script(HttpResponse(200, reply))
        val r = QuickImporter(LlmClient(t)).lookup(request, choice, limits, UsageLedger()) as QuickImportResult.Success
        assertEquals("Quest bar", r.json["name"]!!.jsonPrimitive.content)
        assertTrue(r.searchedWeb)
        val tool = t.bodies[0]["tools"]!!.jsonArray[0].jsonObject
        assertEquals("web_search_20260318", tool["type"]!!.jsonPrimitive.content)
        assertEquals("web_search", tool["name"]!!.jsonPrimitive.content)
        // 1000 in at $4/M + 100 out at $20/M + 2 searches at $0.01
        assertEquals(0.004 + 0.002 + 0.02, r.usage.costUsd, 1e-9)
        assertTrue(t.bodies[0]["system"]!!.jsonPrimitive.content.contains("Search the web first"))
    }

    @Test fun `paused turn is continued with the assistant content`() {
        val paused = """{"content":[{"type":"server_tool_use","id":"s1","name":"web_search","input":{}}],"stop_reason":"pause_turn","usage":{"input_tokens":10,"output_tokens":5}}"""
        val done = """{"content":[{"type":"text","text":"{\"name\":\"x\",\"kcal\":1}"}],"stop_reason":"end_turn","usage":{"input_tokens":20,"output_tokens":5}}"""
        val t = Script(HttpResponse(200, paused), HttpResponse(200, done))
        val r = QuickImporter(LlmClient(t)).lookup(request, choice, limits, UsageLedger()) as QuickImportResult.Success
        assertEquals(30, r.usage.inputTokens)
        val messages = t.bodies[1]["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("assistant", messages[1].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test fun `a 400 with search retries once without it`() {
        val ok = """{"content":[{"type":"text","text":"{\"name\":\"x\",\"kcal\":1}"}],"stop_reason":"end_turn","usage":{"input_tokens":20,"output_tokens":5}}"""
        val t = Script(HttpResponse(400, """{"error":{"message":"tool not allowed"}}"""), HttpResponse(200, ok))
        val r = QuickImporter(LlmClient(t)).lookup(request, choice, limits, UsageLedger()) as QuickImportResult.Success
        assertFalse(r.searchedWeb)
        assertNull(t.bodies[1]["tools"])
    }

    @Test fun `openrouter uses the web plugin, openai does not search, gemini grounds`() {
        val chat = """{"choices":[{"message":{"content":"{\"kcal\":1}"},"finish_reason":"stop"}],"usage":{"prompt_tokens":10,"completion_tokens":20}}"""
        val or = Script(HttpResponse(200, chat))
        QuickImporter(LlmClient(or)).lookup(request, ProviderChoice(ProviderId.OPENROUTER, "anthropic/claude-opus-5-5", "k"), limits, UsageLedger())
        assertEquals("web", or.bodies[0]["plugins"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
        val oa = Script(HttpResponse(200, chat))
        val r = QuickImporter(LlmClient(oa)).lookup(request, ProviderChoice(ProviderId.OPENAI, "gpt-6.2-sol", "k"), limits, UsageLedger()) as QuickImportResult.Success
        assertNull(oa.bodies[0]["plugins"])
        assertFalse(r.searchedWeb)
        val gem = Script(HttpResponse(200, """{"candidates":[{"content":{"parts":[{"text":"{\"kcal\":2}"}]},"finishReason":"STOP","groundingMetadata":{"webSearchQueries":["a"]}}],"usageMetadata":{"promptTokenCount":5,"candidatesTokenCount":5}}"""))
        val g = QuickImporter(LlmClient(gem)).lookup(request, ProviderChoice(ProviderId.GEMINI, "gemini-3.8-flash", "k"), limits, UsageLedger()) as QuickImportResult.Success
        assertTrue(gem.bodies[0]["tools"]!!.jsonArray[0].jsonObject.containsKey("google_search"))
        assertTrue(g.searchedWeb)
    }

    @Test fun `limits apply before any request`() {
        val t = Script()
        val r = QuickImporter(LlmClient(t)).lookup(request, choice, limits.copy(monthlyBudgetUsd = 0.0), UsageLedger())
        assertTrue(r is QuickImportResult.Failure)
        assertTrue(t.bodies.isEmpty())
    }

    @Test fun `unreadable reply is a failure that still reports usage`() {
        val t = Script(HttpResponse(200, """{"content":[{"type":"text","text":"sorry"}],"stop_reason":"end_turn","usage":{"input_tokens":1,"output_tokens":1}}"""))
        val r = QuickImporter(LlmClient(t)).lookup(request.copy(webSearch = false), choice, limits, UsageLedger()) as QuickImportResult.Failure
        assertTrue(r.usage != null)
        assertNull(t.bodies[0]["tools"])
    }
}
