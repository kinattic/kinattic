package app.fittrack.planner

import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.tr

import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.Record
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Which provider and model a request goes to, with the key to use. */
data class ProviderChoice(val provider: ProviderId, val model: String, val apiKey: String)

sealed interface PlanResult {
    data class Success(val plan: Plan, val usage: UsageEntry) : PlanResult
    data class Failure(val message: String, val usage: UsageEntry? = null) : PlanResult
}

/**
 * Builds the prompt from the record store and the installed plugins, checks the
 * spending limits, calls the provider, parses the plan and reports what it cost.
 * Blocking: run it on a background thread.
 */
class Planner(
    private val client: LlmClient = LlmClient(),
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val person = PersonContext(zone)

    /**
     * [attached] is what the person chose to send, in their order (see [AttachedInfo]). Null means
     * no choice exists (no plugin offers any information), and the built-in summary goes instead.
     */
    data class Request(
        val text: String, val horizon: Horizon, val start: LocalDate,
        val attached: List<AttachedInfo>? = null,
        /** Photos and files the person added to this request. */
        val files: List<AiAttachment> = emptyList(),
    )

    /** The exact prompt that would be sent, also used for the cost estimate. */
    fun prompt(request: Request, records: List<Record>, capabilities: List<PlannerCapability>): Pair<String, String> {
        val about = request.attached?.let { person.describeAttached(it, clock()) } ?: person.describe(records, clock())
        return Prompts.system(capabilities, request.horizon) to Prompts.user(request.text, request.horizon, request.start, about, request.files.map { it.name })
    }

    /**
     * The same request as one JSON text to paste into any AI chat by hand, for when the provider is
     * offline. Attached files cannot travel in it, so only their names are mentioned.
     */
    fun exportPrompt(request: Request, records: List<Record>, capabilities: List<PlannerCapability>): String {
        val (system, user) = prompt(request, records, capabilities)
        val o = kotlinx.serialization.json.buildJsonObject {
            put("format", kotlinx.serialization.json.JsonPrimitive("fittrack-assistant-prompt"))
            put("instructions", kotlinx.serialization.json.JsonPrimitive(system))
            put("request", kotlinx.serialization.json.JsonPrimitive(user))
            put("answer", kotlinx.serialization.json.JsonPrimitive("Follow the instructions and reply with only the JSON they describe."))
        }
        return kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), o)
    }

    /** Upper bound on what the request costs: estimated input plus the whole output allowance. */
    fun worstCaseCost(choice: ProviderChoice, prompt: Pair<String, String>, limits: UsageLimits, livePrices: Map<String, Price>, files: List<AiAttachment> = emptyList()): Double {
        val price = Pricing.priceOf(choice.provider, choice.model, livePrices)
        return price.cost(Pricing.estimateTokens(prompt.first + prompt.second) + Pricing.attachmentTokens(files), limits.maxOutputTokens.toLong()) +
            Pricing.attachmentCost(choice.provider, files)
    }

    fun plan(
        request: Request,
        records: List<Record>,
        capabilities: List<PlannerCapability>,
        choice: ProviderChoice,
        limits: UsageLimits,
        ledger: UsageLedger,
        livePrices: Map<String, Price> = emptyMap(),
    ): PlanResult {
        val prompt = prompt(request, records, capabilities)
        val now = clock()
        when (val check = ledger.check(limits, worstCaseCost(choice, prompt, limits, livePrices, request.files), now)) {
            is LimitCheck.Blocked -> return PlanResult.Failure(check.reason)
            LimitCheck.Allowed -> Unit
        }
        val effort = if (request.horizon == Horizon.TODAY) LlmClient.Effort.LOW else LlmClient.Effort.MEDIUM
        val completion = try {
            client.complete(choice.provider, choice.apiKey, choice.model, prompt.first, prompt.second, limits.maxOutputTokens, effort, files = request.files)
        } catch (e: LlmException) {
            return PlanResult.Failure(e.message ?: tr("The request failed."))
        } catch (e: java.io.IOException) {
            return PlanResult.Failure(tr("Network error: {0}", e.message ?: "no connection"))
        }
        val price = Pricing.priceOf(choice.provider, choice.model, livePrices)
        val usage = UsageEntry(now, choice.provider, choice.model, completion.inputTokens, completion.outputTokens, price.cost(completion.inputTokens, completion.outputTokens))
        val id = UUID.randomUUID().toString()
        val plan = try {
            PlanReply.parse(completion.text, request.start, id)
        } catch (e: Exception) {
            val why = if (completion.truncated) tr("The reply hit the output limit ({0} tokens) before the plan was complete. ", limits.maxOutputTokens) +
                tr("Raise \"max output per request\" in Assistant settings or ask for a shorter plan.")
            else tr("The reply could not be read as a plan. Try again or pick another model.")
            return PlanResult.Failure(why, usage)
        }
        if (plan.days.isEmpty()) return PlanResult.Failure(tr("The model returned an empty plan. Try again or rephrase."), usage)
        return PlanResult.Success(
            plan.copy(
                id = id,
                prompt = request.text,
                horizon = request.horizon,
                startDate = request.start.toString(),
                createdEpochMs = now,
                provider = choice.provider,
                model = choice.model,
                costUsd = usage.costUsd,
            ),
            usage,
        )
    }

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()
}
