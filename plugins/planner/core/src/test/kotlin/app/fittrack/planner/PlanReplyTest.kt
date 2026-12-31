package app.fittrack.planner

import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.content.ContentPack
import app.fittrack.content.ShareFile
import app.fittrack.content.Sections
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlanReplyTest {
    private val start = LocalDate.of(2026, 12, 22)

    private val reply = """
        ```json
        {"plan": {"title": "Lean week", "summary": "Two rides, one gym day.", "days": [
            {"day": 1, "focus": "Ride", "items": [
              {"type": "ride", "title": "Tempo", "ref": "tempo-40"},
              {"type": "meal", "title": "Breakfast", "ref": "d1-breakfast"}]},
            {"day": 2, "focus": "Gym", "items": [
              {"type": "strength", "title": "Pull", "ref": "Pull A"},
              {"type": "run", "title": "Easy run", "ref": "easy-30-standard"}]}],
          "tips": ["Sleep"]},
         "content": {
          "rideWorkouts": [{"id": "tempo-40", "training_name": "Tempo 40", "duration": 2400,
            "phases": [{"start": 0, "ftp_ratio": 0.55}, {"start": 600, "ftp_ratio": 0.85}, {"start": 2100, "ftp_ratio": 0.5}]}],
          "routines": [{"id": "Pull A", "name": "Pull A", "exercises": [
            {"exerciseId": "face-pull", "sets": [{"reps": 12}]}, {"exerciseId": "pull_up", "sets": [{"reps": 6}]}]}],
          "exercises": [{"id": "face-pull", "name": "Band Face Pull", "muscle": "SHOULDERS", "equipment": "BAND"}],
          "foods": [{"id": "skyr", "name": "Skyr", "kcal": 63, "proteinG": 11, "carbsG": 4, "fatG": 0.2}],
          "meals": [{"id": "d1-breakfast", "name": "Oats with skyr", "meal": "BREAKFAST", "day": 1,
            "foods": [{"foodId": "builtin.oats", "grams": 60}, {"foodId": "skyr", "grams": 150}]}],
          "activities": [{"name": "Not allowed here"}],
          "unknownThing": [{"id": "x"}]
         }}
        ```
    """.trimIndent()

    private fun id(o: JsonObject, key: String = "id") = o[key]!!.jsonPrimitive.content

    @Test fun `new items get plan-scoped ids and every reference follows`() {
        val plan = PlanReply.parse(reply, start, "ABCD1234-ffff")
        assertEquals(setOf(Sections.RIDE_WORKOUTS, Sections.ROUTINES, Sections.EXERCISES, Sections.FOODS, Sections.MEALS), plan.content.keys)
        assertEquals("ai-abcd1234-tempo-40", id(plan.content.getValue(Sections.RIDE_WORKOUTS).single()))
        assertEquals("ai-abcd1234-tempo-40", plan.days[0].items[0].ref)
        assertEquals("ai-abcd1234-d1-breakfast", plan.days[0].items[1].ref)
        assertEquals("ai-abcd1234-pull-a", plan.days[1].items[0].ref)
        // A ref to something the app already has stays as it is.
        assertEquals("easy-30-standard", plan.days[1].items[1].ref)
        val routine = plan.content.getValue(Sections.ROUTINES).single()
        val exIds = (routine["exercises"] as JsonArray).map { id(it as JsonObject, "exerciseId") }
        assertEquals(listOf("ai-abcd1234-face-pull", "pull_up"), exIds)
        val meal = plan.content.getValue(Sections.MEALS).single()
        assertEquals(listOf("builtin.oats", "ai-abcd1234-skyr"), (meal["foods"] as JsonArray).map { id(it as JsonObject, "foodId") })
        assertEquals("2026-12-23", plan.days[1].date)
    }

    @Test fun `old replies without content still read`() {
        val plan = PlanReply.parse("""{"title": "Old", "days": [{"day": 1, "items": [{"type": "ride", "phases": [{"minutes": 20, "ftpPercent": 60}]}]}]}""", start, "p")
        assertEquals("Old", plan.title)
        assertTrue(plan.content.isEmpty())
        assertNull(PlanReply.pack(plan, "x"))
        assertEquals(20, plan.days[0].items[0].durationMin)
    }

    @Test fun `the plan content installs as a valid pack`() {
        val plan = PlanReply.parse(reply, start, "abcd1234").copy(id = "abcd1234-5678")
        val pack = PlanReply.pack(plan, "AI plan: Lean week")!!
        val back = ContentPack.parse(ContentPack.encode(pack))
        assertEquals("ai-plan-abcd12345678", back.id)
        assertEquals(1, back.content.getValue(Sections.MEALS).size)
        assertEquals("ai-abcd1234-tempo-40", id(PlanReply.ownItem(plan, plan.days[0].items[0])!!))
    }

    @Test fun `sharing a plan puts its content in the file and points items at it`() {
        val plan = PlanReply.parse(reply, start, "abcd1234").copy(id = "abcd1234")
        val file = ShareFile()
        PlanContent.share(file, plan, own = true, exerciseId = { it }, foodId = { it })
        val pack = file.build("Lean week")
        val ride = pack.content.getValue(Sections.RIDE_WORKOUTS).single()
        val sharedPlan = pack.content.getValue(Sections.PLANS).single()
        val firstItem = ((sharedPlan["days"] as JsonArray)[0] as JsonObject)["items"] as JsonArray
        assertEquals(id(ride), id(firstItem[0] as JsonObject, "ref"))
        assertTrue(id(ride).startsWith("s-"))
        val routine = pack.content.getValue(Sections.ROUTINES).single()
        val exercise = pack.content.getValue(Sections.EXERCISES).single()
        assertEquals(id(exercise), id((routine["exercises"] as JsonArray)[0] as JsonObject, "exerciseId"))
        val meal = pack.content.getValue(Sections.MEALS).single()
        val food = pack.content.getValue(Sections.FOODS).single()
        assertEquals(id(food), id((meal["foods"] as JsonArray)[1] as JsonObject, "foodId"))
        // The shared file reads back as a pack.
        ContentPack.parse(ContentPack.encode(pack))
    }

    @Test fun `prompt carries the formats for the plugins that are on`() {
        val ride = Prompts.formats(setOf(PlanItemType.RIDE))
        assertTrue(ride.contains("REPLY FORMAT"))
        assertTrue(ride.contains("rideWorkouts item"))
        assertTrue(!ride.contains("meals item"))
        val all = Prompts.formats(PlanItemType.entries.toSet())
        listOf("runWorkouts item", "routines item", "exercises item", "meals item", "foods item").forEach { assertTrue(it, all.contains(it)) }
        // Small enough not to blow up every request (~1.5k tokens at most).
        assertTrue(all.length.toString(), Pricing.estimateTokens(all) < 1800)
    }
}
