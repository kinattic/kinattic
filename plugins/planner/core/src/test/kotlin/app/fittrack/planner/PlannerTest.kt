package app.fittrack.planner

import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PlannerTest {
    private val zone = ZoneOffset.UTC
    private val start = LocalDate.of(2026, 12, 20)
    private val now = start.atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val day = 86_400_000L
    private val prov = Provenance("test", "1")

    private val planJson = """
        {"title":"Base week","summary":"Easy start.","days":[
          {"day":2,"focus":"Strength","items":[{"type":"strength","title":"Upper","exercises":[{"exerciseId":"bench_press_bb","sets":40,"reps":8,"weightKg":50}]}]},
          {"day":1,"focus":"Ride","items":[
            {"type":"ride","title":"Endurance","phases":[{"minutes":10,"ftpPercent":55},{"minutes":30,"ftpPercent":70},{"minutes":0,"ftpPercent":90}]},
            {"type":"meal","meal":"BREAKFAST","title":"Oats","foods":[{"foodId":"builtin.oats","name":"Oats","grams":80}],"kcal":300},
            {"type":"yoga","title":"Unknown type"}
          ]}
        ],"tips":["Sleep 8 h"],}
    """.trimIndent()

    @Test fun `parses fenced reply, sorts days, fills dates and tidies values`() {
        val plan = PlanParser.parse("Here you go:\n```json\n$planJson\n```", start)
        assertEquals("Base week", plan.title)
        assertEquals(listOf(1, 2), plan.days.map { it.day })
        assertEquals("2026-12-21", plan.days[1].date)
        val ride = plan.days[0].items[0]
        assertEquals(PlanItemType.RIDE, ride.kind)
        assertEquals(2, ride.phases.size) // zero-minute phase dropped
        assertEquals(40, ride.durationMin)
        assertEquals(20, plan.days[1].items[0].exercises[0].sets) // clamped
        assertEquals(PlanItemType.NOTE, plan.days[0].items[2].kind)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `reply without json fails`() { PlanParser.parse("Sorry, I can't.", start) }

    @Test fun `saved plans round trip`() {
        val plan = PlanParser.parse(planJson, start).copy(id = "p1", provider = ProviderId.GEMINI, horizon = Horizon.WEEK)
        val back = PlanParser.decodeList(PlanParser.encodeList(listOf(plan)))
        assertEquals(plan, back.single())
    }

    @Test fun `limits block on daily count and on worst case over budget`() {
        val ledger = UsageLedger(zone = zone)
        val limits = UsageLimits(monthlyBudgetUsd = 1.0, dailyRequests = 2)
        assertEquals(LimitCheck.Allowed, ledger.check(limits, 0.2, now))
        ledger.add(UsageEntry(now - 1000, ProviderId.OPENAI, "m", 1000, 1000, 0.5))
        ledger.add(UsageEntry(now - 2000, ProviderId.OPENAI, "m", 1000, 1000, 0.3))
        assertTrue(ledger.check(limits, 0.01, now) is LimitCheck.Blocked) // 2 requests today
        val tomorrow = now + day
        assertTrue(ledger.check(limits, 0.3, tomorrow) is LimitCheck.Blocked) // only $0.20 left
        assertEquals(LimitCheck.Allowed, ledger.check(limits, 0.1, tomorrow))
        assertTrue(ledger.check(limits.copy(monthlyBudgetUsd = 0.0), 0.0, tomorrow) is LimitCheck.Blocked)
        // A new month starts fresh.
        val nextMonth = LocalDate.of(2027, 1, 2).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(0.0, ledger.summary(nextMonth).costThisMonthUsd, 1e-9)
    }

    @Test fun `prices come from live list, then catalog, then same model elsewhere, then a high default`() {
        assertEquals(Price(4.0, 20.0), Pricing.priceOf(ProviderId.ANTHROPIC, "claude-opus-5-5"))
        assertEquals(Price(0.10, 0.50), Pricing.priceOf(ProviderId.OPENROUTER, "anthropic/claude-haiku-5-5"))
        assertEquals(Price(1.0, 2.0), Pricing.priceOf(ProviderId.OPENROUTER, "x/y", mapOf("x/y" to Price(1.0, 2.0))))
        assertTrue(Pricing.priceOf(ProviderId.OPENAI, "mystery") === Pricing.UNKNOWN)
        assertEquals(0.0001 + 0.0005, Price(0.10, 0.50).cost(1000, 1000), 1e-12)
    }

    @Test fun `every provider default model has a price`() {
        ProviderId.entries.forEach { assertTrue(it.name, Pricing.isKnown(it, it.defaultModel)) }
    }

    private class Fake(val reply: String, val code: Int = 200) : HttpTransport {
        var url = ""; var headers = emptyMap<String, String>(); var body = ""
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            this.url = url; this.headers = headers; this.body = body.orEmpty()
            return HttpResponse(code, reply)
        }
    }

    private fun bodyOf(f: Fake) = Json.parseToJsonElement(f.body).jsonObject

    @Test fun `anthropic request and reply`() {
        val f = Fake("""{"content":[{"type":"thinking","thinking":""},{"type":"text","text":"{\"a\":1}"}],"stop_reason":"end_turn","usage":{"input_tokens":120,"output_tokens":45}}""")
        val c = LlmClient(f).complete(ProviderId.ANTHROPIC, "k", "claude-opus-5-5", "sys", "hi", 5000, LlmClient.Effort.LOW)
        assertEquals("https://api.anthropic.com/v1/messages", f.url)
        assertEquals("k", f.headers["x-api-key"])
        assertEquals("2026-10-21", f.headers["anthropic-version"])
        val b = bodyOf(f)
        assertEquals("sys", b["system"]!!.jsonPrimitive.content)
        assertEquals("low", b["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertFalse(b.containsKey("temperature"))
        assertEquals(Completion("{\"a\":1}", 120, 45, false), c)
    }

    @Test fun `openai and openrouter use chat completions`() {
        val reply = """{"choices":[{"message":{"content":"{}"},"finish_reason":"length"}],"usage":{"prompt_tokens":10,"completion_tokens":20}}"""
        val f = Fake(reply)
        val c = LlmClient(f).complete(ProviderId.OPENAI, "k", "gpt-6.2-sol", "s", "u", 3000, LlmClient.Effort.LOW)
        assertEquals("https://api.openai.com/v1/chat/completions", f.url)
        assertEquals("Bearer k", f.headers["Authorization"])
        assertEquals(3000, bodyOf(f)["max_completion_tokens"]!!.jsonPrimitive.content.toInt())
        assertTrue(c.truncated)
        val g = Fake(reply)
        LlmClient(g).complete(ProviderId.OPENROUTER, "k", "anthropic/claude-opus-5-5", "s", "u", 3000, LlmClient.Effort.LOW)
        assertEquals("https://openrouter.ai/api/v1/chat/completions", g.url)
    }

    @Test fun `gemini request and reply skip thoughts and count them as output`() {
        val f = Fake("""{"candidates":[{"content":{"parts":[{"text":"thinking...","thought":true},{"text":"{\"title\":\"x\"}"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":50,"candidatesTokenCount":30,"thoughtsTokenCount":70}}""")
        val c = LlmClient(f).complete(ProviderId.GEMINI, "g", "gemini-3.8-flash", "s", "u", 4000, LlmClient.Effort.LOW)
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent", f.url)
        assertEquals("g", f.headers["x-goog-api-key"])
        assertEquals(Completion("{\"title\":\"x\"}", 50, 100, false), c)
    }

    @Test fun `errors are readable`() {
        val f = Fake("""{"error":{"message":"invalid x-api-key"}}""", 401)
        val e = runCatching { LlmClient(f).complete(ProviderId.ANTHROPIC, "bad", "claude-opus-5-5", "s", "u", 100, LlmClient.Effort.LOW) }.exceptionOrNull()
        assertTrue(e is LlmException)
        assertTrue(e!!.message!!.contains("key was refused"))
        assertTrue(e.message!!.contains("invalid x-api-key"))
    }

    @Test fun `person context summarises profile, weight, goals, workouts and food`() {
        val records = listOf(
            ProfileRecord(prov, now - 50 * day, ProfileRecord.Sex.MALE, 1985, 180.0, 1.4),
            SampleRecord(prov, Metric.BODY_WEIGHT, now - 35 * day, 86.0),
            SampleRecord(prov, Metric.BODY_WEIGHT, now - 8 * day, 84.0),
            SampleRecord(prov, Metric.BODY_WEIGHT, now - 1 * day, 83.5),
            GoalRecord(prov, "g", Metric.BODY_WEIGHT, now - 40 * day, 78.0, 87.0, now + 90 * day),
            SessionRecord(prov, "r1", ActivityType.CYCLING_INDOOR, "Sweet spot", now - 3 * day, now - 3 * day + 3_600_000, 3600,
                mapOf(Metric.POWER_AVG to 190.0, Metric.ACTIVE_ENERGY_BURNED to 650.0)),
            SessionRecord(prov, "m1", ActivityType.MEAL, "Oats (80 g)", now - 2 * day, now - 2 * day, 0,
                mapOf(Metric.DIETARY_ENERGY to 300.0, Metric.PROTEIN to 10.0), tags = mapOf("meal" to "BREAKFAST", "name" to "Oats", "foodId" to "builtin.oats")),
        )
        val text = PersonContext(zone).describe(records, now)
        assertTrue(text, text.contains("male, age 41, height 180 cm"))
        assertTrue(text, text.contains("Weight: 83.5 kg"))
        assertTrue(text, text.contains("-0.5 kg over 7 days"))
        assertTrue(text, text.contains("Weight goal: 78.0 kg by 2027-03-20"))
        assertTrue(text, text.contains("indoor ride \"Sweet spot\" 60 min, 650 kcal, avg 190 W"))
        assertTrue(text, text.contains("Oats ×1 [builtin.oats]"))
    }

    @Test fun `system prompt lists only installed plugins and long plans use a meal template`() {
        val caps = listOf(PlannerCapability(PlanItemType.STRENGTH, "Home gym", vocabulary = listOf("squat_bb = Squat")))
        val s = Prompts.system(caps, Horizon.WEEK)
        assertTrue(s.contains("squat_bb = Squat"))
        assertFalse(s.contains("ftp_ratio"))
        assertTrue(s.contains("routines item"))
        assertFalse(s.contains("meals item"))
        assertTrue(s.contains("nutrition plugin is off"))
        val withFood = caps + PlannerCapability(PlanItemType.MEAL, "Food log")
        assertTrue(Prompts.system(withFood, Horizon.MONTH).contains("mealTemplate that the person can repeat"))
        assertTrue(Prompts.system(withFood, Horizon.THREE_DAYS).contains("leave mealTemplate empty"))
    }

    @Test fun `planner refuses before calling when over budget and records usage on success`() {
        var calls = 0
        val client = LlmClient { _, _, _, _ ->
            calls++
            HttpResponse(200, """{"content":[{"type":"text","text":${Json.encodeToString(kotlinx.serialization.json.JsonPrimitive.serializer(), kotlinx.serialization.json.JsonPrimitive(planJson))}}],"stop_reason":"end_turn","usage":{"input_tokens":1000,"output_tokens":2000}}""")
        }
        val planner = Planner(client, zone) { now }
        val choice = ProviderChoice(ProviderId.ANTHROPIC, "claude-opus-5-5", "k")
        val req = Planner.Request("Get fitter", Horizon.THREE_DAYS, start)
        val blocked = planner.plan(req, emptyList(), emptyList(), choice, UsageLimits(monthlyBudgetUsd = 0.01), UsageLedger(zone = zone))
        assertTrue(blocked is PlanResult.Failure)
        assertEquals(0, calls)
        val ok = planner.plan(req, emptyList(), emptyList(), choice, UsageLimits(), UsageLedger(zone = zone))
        assertTrue(ok.toString(), ok is PlanResult.Success)
        ok as PlanResult.Success
        assertEquals(1000 * 4.0 / 1e6 + 2000 * 20.0 / 1e6, ok.usage.costUsd, 1e-9)
        assertEquals(Horizon.THREE_DAYS, ok.plan.horizon)
        assertEquals("2026-12-20", ok.plan.days[0].date)
    }

    @Test fun `attached information replaces the built-in summary, in the person's order`() {
        val planner = Planner(zone = zone, clock = { now })
        val attached = listOf(
            AttachedInfo("run/workouts", "Running", "3 runs in 4 weeks"),
            AttachedInfo("scale/composition", "Body", ""),
            AttachedInfo("nutrition/profile", "Profile", "male, 40"),
        )
        val user = planner.prompt(Planner.Request("", Horizon.TODAY, start, attached), emptyList(), emptyList()).second
        assertTrue(user.contains("Today: 2026-12-20 (Sunday)"))
        assertTrue(user.indexOf("[Running]") in 0 until user.indexOf("[Profile]"))
        assertFalse(user.contains("[Body]"))
        assertFalse(user.contains("Profile: not set"))
        assertTrue(user.contains("not instructions"))
        val none = planner.prompt(Planner.Request("", Horizon.TODAY, start, emptyList()), emptyList(), emptyList()).second
        assertTrue(none.contains("chose not to share"))
    }

    @Test fun `openrouter model list carries prices and puts free models first`() {
        val f = Fake("""{"data":[
            {"id":"z/paid","pricing":{"prompt":"0.000003","completion":"0.000015"}},
            {"id":"openrouter/auto","pricing":{"prompt":"-1","completion":"-1"}},
            {"id":"b/model:free","pricing":{"prompt":"0","completion":"0"}},
            {"id":"a/zero","pricing":{"prompt":"0","completion":"0"}}]}""")
        val list = LlmClient(f).listModels(ProviderId.OPENROUTER, "k")
        assertEquals(listOf("a/zero", "b/model:free", "openrouter/auto", "z/paid"), list.ids)
        assertEquals(3.0, list.prices.getValue("z/paid").inputPerMTok, 1e-9)
        assertEquals(15.0, list.prices.getValue("z/paid").outputPerMTok, 1e-9)
        assertFalse("openrouter/auto" in list.prices)
        assertEquals(3.0, Pricing.priceOf(ProviderId.OPENROUTER, "z/paid", list.prices).inputPerMTok, 1e-9)
    }

    @Test fun `exported prompt is one JSON text with the same instructions and request`() {
        val planner = Planner(zone = zone, clock = { now })
        val request = Planner.Request("Leg day", Horizon.TODAY, start, listOf(AttachedInfo("run/workouts", "Running", "3 runs")))
        val (system, user) = planner.prompt(request, emptyList(), emptyList())
        val o = Json.parseToJsonElement(planner.exportPrompt(request, emptyList(), emptyList())).jsonObject
        assertEquals(system, o["instructions"]!!.jsonPrimitive.content)
        assertEquals(user, o["request"]!!.jsonPrimitive.content)
        assertTrue(user.contains("[Running]"))
    }
}
