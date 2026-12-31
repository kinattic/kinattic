package app.fittrack.planner

import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.tr

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.ceil
import app.fittrack.plugin.dayOf

/**
 * Spending guards the person can change in settings. The defaults allow a few dozen
 * plans a month on the default models while capping the worst case at a few dollars.
 */
@Serializable
data class UsageLimits(
    /** Estimated spend across all providers per calendar month, in USD. 0 = no AI calls. */
    val monthlyBudgetUsd: Double = DEFAULT_MONTHLY_BUDGET_USD,
    /** Requests per day across all providers. */
    val dailyRequests: Int = DEFAULT_DAILY_REQUESTS,
    /** Ceiling on output (including reasoning) tokens for one request. */
    val maxOutputTokens: Int = DEFAULT_MAX_OUTPUT_TOKENS,
) {
    companion object {
        const val DEFAULT_MONTHLY_BUDGET_USD = 5.0
        const val DEFAULT_DAILY_REQUESTS = 20
        const val DEFAULT_MAX_OUTPUT_TOKENS = 12_000
        const val MIN_OUTPUT_TOKENS = 2_000
        const val MAX_OUTPUT_TOKENS = 64_000
    }
}

/** Prices in USD per million tokens. */
data class Price(val inputPerMTok: Double, val outputPerMTok: Double) {
    fun cost(inputTokens: Long, outputTokens: Long): Double =
        inputTokens * inputPerMTok / 1_000_000 + outputTokens * outputPerMTok / 1_000_000
}

object Pricing {
    /** Used for models we have no price for, deliberately on the high side so budgets hold. */
    val UNKNOWN = Price(8.0, 40.0)

    /** [live] holds prices a provider reported (OpenRouter's model list), keyed by model id. */
    fun priceOf(provider: ProviderId, modelId: String, live: Map<String, Price> = emptyMap()): Price {
        live[modelId]?.let { return it }
        provider.option(modelId)?.let { return Price(it.inputPerMTok, it.outputPerMTok) }
        // Same model through another provider (e.g. "anthropic/claude-opus-5-5" on OpenRouter).
        val bare = modelId.substringAfterLast('/')
        ProviderId.entries.forEach { p -> p.option(bare)?.let { return Price(it.inputPerMTok, it.outputPerMTok) } }
        return UNKNOWN
    }

    fun isKnown(provider: ProviderId, modelId: String, live: Map<String, Price> = emptyMap()): Boolean =
        priceOf(provider, modelId, live) !== UNKNOWN

    /**
     * Rough USD for web searches on top of tokens (list prices, Dec 2026): Anthropic $10 per 1000
     * searches, OpenRouter's web plugin about $4 per 1000 results (4 results a request),
     * Gemini grounding about $14 per 1000 search queries. OpenAI: no search through this app.
     */
    fun webSearchCost(provider: ProviderId, searches: Int): Double = searches * when (provider) {
        ProviderId.ANTHROPIC -> 0.010
        ProviderId.OPENROUTER -> 0.004 * LlmClient.OPENROUTER_WEB_RESULTS
        ProviderId.GEMINI -> 0.014
        ProviderId.OPENAI -> 0.0
    }

    /** Most search results a request can add to the input, for the worst-case estimate. */
    fun webSearchInputTokens(provider: ProviderId): Long = when (provider) {
        ProviderId.ANTHROPIC -> 25_000L
        ProviderId.OPENROUTER -> 6_000L
        else -> 0L
    }

    /**
     * Rough input tokens for attached files, on the high side: images by area (one token per 28 x 28
     * pixels, the densest of the providers), PDFs by page (each page is sent as text and as a picture).
     */
    fun attachmentTokens(files: List<AiAttachment>): Long = files.sumOf { f ->
        when (f.kind) {
            AiAttachment.Kind.IMAGE -> (ceil(f.width / 28.0) * ceil(f.height / 28.0)).toLong().coerceAtLeast(1_200L)
            AiAttachment.Kind.PDF -> f.pages * 5_000L
            AiAttachment.Kind.TEXT -> estimateTokens(f.text)
        }
    }

    /** Input tokens of recorded speech: Gemini counts 32 a second. */
    fun audioTokens(seconds: Double): Long = ceil(seconds * 32).toLong()

    /** Most a provider charges for reading files on top of tokens: OpenRouter's PDF reader, for models that can't read PDFs. */
    fun attachmentCost(provider: ProviderId, files: List<AiAttachment>): Double =
        if (provider == ProviderId.OPENROUTER) files.sumOf { it.pages } * 0.002 else 0.0

    /** Most searches a request can run, for the worst-case estimate. */
    fun maxWebSearches(provider: ProviderId): Int = when (provider) {
        ProviderId.ANTHROPIC -> LlmClient.MAX_WEB_SEARCHES
        ProviderId.OPENROUTER -> 1
        ProviderId.GEMINI -> 3
        ProviderId.OPENAI -> 0
    }

    /** Rough token count for text we send: about 3.5 characters per token, rounded up. */
    fun estimateTokens(text: String): Long = ceil(text.length / 3.5).toLong()
}

@Serializable
data class UsageEntry(
    val timeEpochMs: Long,
    val provider: ProviderId,
    val model: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val costUsd: Double,
)

data class UsageSummary(
    val requestsToday: Int,
    val costThisMonthUsd: Double,
    val tokensThisMonth: Long,
    val requestsThisMonth: Int,
)

sealed interface LimitCheck {
    data object Allowed : LimitCheck
    data class Blocked(val reason: String) : LimitCheck
}

/** Every AI request the planner made, for limits and the usage card in settings. */
class UsageLedger(entries: List<UsageEntry> = emptyList(), private val zone: ZoneId = ZoneId.systemDefault()) {
    private val list = entries.toMutableList()
    val entries: List<UsageEntry> @Synchronized get() = list.toList()

    @Synchronized fun add(entry: UsageEntry) { list.add(entry) }

    @Synchronized fun summary(nowEpochMs: Long): UsageSummary {
        val today = date(nowEpochMs)
        val month = YearMonth.from(today)
        val thisMonth = list.filter { YearMonth.from(date(it.timeEpochMs)) == month }
        return UsageSummary(
            requestsToday = list.count { date(it.timeEpochMs) == today },
            costThisMonthUsd = thisMonth.sumOf { it.costUsd },
            tokensThisMonth = thisMonth.sumOf { it.inputTokens + it.outputTokens },
            requestsThisMonth = thisMonth.size,
        )
    }

    /**
     * Whether one more request fits: under the daily request cap, and the worst case
     * (estimated input plus the full output allowance) fits in what is left of the month's budget.
     */
    fun check(limits: UsageLimits, worstCaseCostUsd: Double, nowEpochMs: Long): LimitCheck {
        val s = summary(nowEpochMs)
        if (limits.monthlyBudgetUsd <= 0.0) return LimitCheck.Blocked(tr("AI is off: the monthly budget is 0. Raise it in Assistant settings."))
        if (s.requestsToday >= limits.dailyRequests) {
            return LimitCheck.Blocked(tr("Daily limit reached ({0} requests). It resets at midnight, or raise it in Assistant settings.", limits.dailyRequests))
        }
        val left = limits.monthlyBudgetUsd - s.costThisMonthUsd
        if (worstCaseCostUsd > left) {
            return LimitCheck.Blocked(
                tr("This request could cost up to {0}, and {1} is left of this month's ", usd(worstCaseCostUsd), usd(left.coerceAtLeast(0.0))) +
                    tr("{0} budget. Pick a cheaper model, a shorter plan, or raise the budget in Assistant settings.", usd(limits.monthlyBudgetUsd)),
            )
        }
        return LimitCheck.Allowed
    }

    private fun date(ms: Long): LocalDate = dayOf(ms, zone)

    companion object {
        fun usd(v: Double): String = if (v < 0.01 && v > 0) "<$0.01" else "$" + "%.2f".format(v)
    }
}
