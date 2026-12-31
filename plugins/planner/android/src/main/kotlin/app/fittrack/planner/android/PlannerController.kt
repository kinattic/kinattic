package app.fittrack.planner.android

import app.fittrack.plugin.plan.PlanItem
import app.fittrack.shared.android.pluginScope
import app.fittrack.shared.android.PluginFiles
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.content.ContentLibrary
import app.fittrack.content.Sections
import app.fittrack.planner.PlanContent
import android.content.Intent
import android.net.Uri
import app.fittrack.planner.AttachedInfo
import app.fittrack.planner.Horizon
import app.fittrack.planner.Pricing
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import app.fittrack.planner.PromptEntry
import app.fittrack.planner.PromptHistory
import app.fittrack.planner.PromptOutcome
import app.fittrack.plugin.PromptInfo
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import app.fittrack.planner.LlmClient
import app.fittrack.planner.LlmException
import app.fittrack.planner.Plan
import app.fittrack.planner.PlanParser
import app.fittrack.planner.PlanResult
import app.fittrack.planner.Planner
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.planner.Price
import app.fittrack.planner.ProviderChoice
import app.fittrack.planner.ProviderId
import app.fittrack.planner.UsageEntry
import app.fittrack.planner.UsageLedger
import app.fittrack.planner.UsageLimits
import app.fittrack.planner.UsageSummary
import app.fittrack.planner.VoiceNote
import app.fittrack.planner.VoiceNoteResult
import app.fittrack.planner.VoiceNoteWriter
import app.fittrack.planner.VoiceService
import app.fittrack.planner.QuickImportResult
import app.fittrack.planner.QuickImporter
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.AiLookup
import app.fittrack.plugin.AiLookupResult
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Record
import app.fittrack.ui.OnlineVoice
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

data class PlannerSettings(
    val provider: ProviderId = ProviderId.ANTHROPIC,
    val models: Map<ProviderId, String> = ProviderId.entries.associateWith { it.defaultModel },
    val limits: UsageLimits = UsageLimits(),
    /** Speech for the AI boxes is written out by the selected provider instead of on the phone. Off until switched on. */
    val voiceOnline: Boolean = false,
) {
    fun model(p: ProviderId = provider): String = models[p] ?: p.defaultModel
}

/** One piece of information in the Plan tab's "What to send" list, with its current text. */
data class InfoChoice(val info: PromptInfo, val on: Boolean, val text: String, val tokens: Long) {
    val empty: Boolean get() = text.isBlank()
}

sealed interface PlannerStatus {
    data object Idle : PlannerStatus
    data class Working(val provider: ProviderId, val model: String, val horizon: Horizon) : PlannerStatus
    data class Error(val message: String) : PlannerStatus
}

/**
 * State and actions for the planner screens: provider keys (in [KeyVault]), model choice,
 * spending limits, the usage ledger and saved plans. Main thread for state; network on IO.
 */
class PlannerController(
    private val context: Context,
    private val records: StateFlow<List<Record>>,
    /** Asked on every request, so it reflects the plugins and their settings right now. */
    private val capabilities: () -> List<PlannerCapability>,
    /**
     * Fills a plan's items in from what they point at ([app.fittrack.planner.PlanItem.ref]): the
     * plan's own content or the app's lists. Run on every refresh, so items follow list changes.
     */
    private val expand: (Plan) -> Plan = { it },
    /** Everything the plugins that are on can attach to a request, asked again on each refresh. */
    private val promptInfo: () -> List<PromptInfo> = { emptyList() },
) {
    private val scope = pluginScope(ID, Dispatchers.Main)
    private val storage = PluginFiles(context, ID) { dataFolders }
    private val prefs = storage.settings
    private val vault = KeyVault(storage)
    private val dir = storage.folder("planner").apply { mkdirs() }
    private val plansFile = File(dir, "plans.json")
    private val usageFile = File(dir, "usage.json")
    private val promptsFile = File(dir, "prompts.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val client = LlmClient()
    private val planner = Planner(client)
    private val importer = QuickImporter(client)
    private val voiceWriter = VoiceNoteWriter(client)
    private val ledger = UsageLedger(loadUsage())

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<PlannerSettings> = _settings.asStateFlow()

    private val _connected = MutableStateFlow(ProviderId.entries.filter { vault.has(it) }.toSet())
    val connected: StateFlow<Set<ProviderId>> = _connected.asStateFlow()

    private val _usage = MutableStateFlow(ledger.summary(System.currentTimeMillis()))
    val usage: StateFlow<UsageSummary> = _usage.asStateFlow()

    /** Plans made on this phone, the ones saved to disk. */
    private var ownPlans: List<Plan> = PlanParser.decodeList(plansFile.takeIf { it.exists() }?.readText().orEmpty())
    private val _plans = MutableStateFlow(mergedPlans())
    /** Newest first, with plans received in shared files. */
    val plans: StateFlow<List<Plan>> = _plans.asStateFlow()

    /** Its settings, for the search on the settings page (see [app.fittrack.plugin.SourcePlugin.options]). */
    val options: PluginOptions get() = PluginOptions(
        tr("Assistant settings"),
        listOf(
            PluginOption(tr("AI provider"), ProviderId.entries.joinToString { it.label }, tr("API key") + " " + tr("model sign in connect")),
            PluginOption(tr("Voice input"), tr("Use your AI provider for voice input"), tr("microphone speech")),
            PluginOption(tr("Spending limits"), listOf(tr("USD / month"), tr("Requests / day"), tr("Max output tokens per request")).joinToString(), tr("budget cost money")),
            PluginOption(tr("Usage"), words = tr("budget cost money")),
        ),
    )

    private val _status = MutableStateFlow<PlannerStatus>(PlannerStatus.Idle)
    val status: StateFlow<PlannerStatus> = _status.asStateFlow()

    /** Model ids fetched from each provider account, for the picker. */
    private val _models = MutableStateFlow<Map<ProviderId, List<String>>>(emptyMap())
    val models: StateFlow<Map<ProviderId, List<String>>> = _models.asStateFlow()
    private val modelsFile = File(dir, "models.json")
    private val _livePrices = MutableStateFlow<Map<String, Price>>(emptyMap())
    /** Prices a provider reported with its model list (OpenRouter), kept across restarts. */
    val prices: StateFlow<Map<String, Price>> = _livePrices.asStateFlow()
    private val livePrices: Map<String, Price> get() = _livePrices.value

    private val _message = MutableStateFlow<String?>(null)
    /** One-off notices for the settings screen (sign-in result, model list errors). */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    private var job: Job? = null

    init {
        loadModels()
        scope.launch { ContentLibrary.state.collect { _plans.value = mergedPlans() } }
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        scope.launch { records.debounce(1_500).collectLatest { refreshInfo() } }
    }

    // --- Recent prompts ------------------------------------------------------

    private val _prompts = MutableStateFlow(loadPrompts())
    /** The last 20 requests, newest first, including the ones that failed. */
    val prompts: StateFlow<List<PromptEntry>> = _prompts.asStateFlow()
    private var currentPrompt: String? = null

    private fun loadPrompts(): List<PromptEntry> = runCatching {
        PromptHistory.settle(json.decodeFromString(ListSerializer(PromptEntry.serializer()), promptsFile.readText()))
    }.getOrDefault(emptyList())

    private fun setPrompts(list: List<PromptEntry>) {
        _prompts.value = list
        scope.launch(Dispatchers.IO) { promptsFile.writeText(json.encodeToString(ListSerializer(PromptEntry.serializer()), list)) }
    }

    private fun startPrompt(text: String, horizon: Horizon, files: List<AiAttachment>): String {
        val id = java.util.UUID.randomUUID().toString()
        setPrompts(PromptHistory.add(_prompts.value, PromptEntry(id, text.trim(), horizon, System.currentTimeMillis(), files = files.map { it.name })))
        return id
    }

    private fun endPrompt(id: String?, outcome: PromptOutcome, message: String? = null, planId: String? = null) {
        id ?: return
        setPrompts(PromptHistory.update(_prompts.value, id) { it.copy(outcome = outcome, message = message, planId = planId) })
    }

    fun deletePrompt(id: String) = setPrompts(_prompts.value.filter { it.id != id })

    // --- What to send ------------------------------------------------------

    private val _info = MutableStateFlow<List<InfoChoice>>(emptyList())
    /** The person's information list, in their order; texts are rendered off the main thread. */
    val info: StateFlow<List<InfoChoice>> = _info.asStateFlow()

    private fun savedOrder(): List<String> = prefs.getString(KEY_INFO_ORDER, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    /** Renders every item with the current records. Blocking: call on IO. */
    private fun renderInfo(): List<InfoChoice> {
        val order = savedOrder().withIndex().associate { (i, id) -> id to i }
        val on = prefs.getStringSet(KEY_INFO_ON, emptySet()).orEmpty()
        val off = prefs.getStringSet(KEY_INFO_OFF, emptySet()).orEmpty()
        val live = records.value
        val now = System.currentTimeMillis()
        return promptInfo().withIndex()
            .sortedWith(compareBy({ order[it.value.id] ?: Int.MAX_VALUE }, { it.index }))
            .map { (_, i) ->
                val text = runCatching { i.render(live, now) }.getOrDefault("")
                InfoChoice(i, i.id in on || (i.id !in off && i.onByDefault), text, if (text.isBlank()) 0 else Pricing.estimateTokens(text))
            }
    }

    fun refreshInfo() {
        scope.launch { _info.value = withContext(Dispatchers.IO) { renderInfo() } }
    }

    /** Moves an item in the list; the order is kept by id, so items of a plugin turned off keep their place. */
    fun moveInfo(from: Int, to: Int) {
        val list = _info.value.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
        _info.value = list
        val ids = list.map { it.info.id }
        prefs.edit().putString(KEY_INFO_ORDER, (ids + savedOrder().filter { it !in ids }).joinToString("\n")).apply()
    }

    fun setInfoOn(id: String, on: Boolean) {
        _info.value = _info.value.map { if (it.info.id == id) it.copy(on = on) else it }
        val onSet = prefs.getStringSet(KEY_INFO_ON, emptySet()).orEmpty().toMutableSet()
        val offSet = prefs.getStringSet(KEY_INFO_OFF, emptySet()).orEmpty().toMutableSet()
        if (on) { onSet += id; offSet -= id } else { offSet += id; onSet -= id }
        prefs.edit().putStringSet(KEY_INFO_ON, onSet).putStringSet(KEY_INFO_OFF, offSet).apply()
    }

    private fun attached(list: List<InfoChoice>): List<AttachedInfo>? =
        list.takeIf { it.isNotEmpty() }?.filter { it.on && !it.empty }?.map { AttachedInfo(it.info.id, it.info.title, it.text) }

    // --- Quick import (AI fill for "add new" screens in every plugin) ---------

    /** Offered to plugins through their context; uses the provider, model and limits set here. */
    val assist: AiAssist = object : AiAssist {
        override val ready: StateFlow<Boolean> = combine(_settings, _connected) { s, c -> s.provider in c }
            .stateIn(scope, SharingStarted.Eagerly, _settings.value.provider in _connected.value)

        override suspend fun lookup(request: AiLookup): AiLookupResult {
            val s = _settings.value
            val key = vault.get(s.provider)
                ?: return AiLookupResult.Failed(tr("Connect an AI provider in Assistant settings first."))
            val choice = ProviderChoice(s.provider, s.model(), key)
            val result = withContext(Dispatchers.IO) { importer.lookup(request, choice, s.limits, ledger, livePrices) }
            return withContext(Dispatchers.Main) {
                when (result) {
                    is QuickImportResult.Success -> {
                        record(result.usage)
                        AiLookupResult.Found(result.json, result.usage.costUsd, result.searchedWeb, modelLabel(s.provider, choice.model))
                    }
                    is QuickImportResult.Failure -> {
                        result.usage?.let(::record)
                        AiLookupResult.Failed(result.message)
                    }
                }
            }
        }
    }

    private fun modelLabel(p: ProviderId, model: String): String = p.option(model)?.label ?: model.substringAfterLast('/')

    /** The microphone of the AI boxes, when the person chose their AI provider over the phone's own recognition. */
    val onlineVoice: OnlineVoice = object : OnlineVoice {
        override val on: StateFlow<Boolean> = combine(_settings, _connected, ::voiceOnline)
            .stateIn(scope, SharingStarted.Eagerly, voiceOnline(_settings.value, _connected.value))
        override val service: String get() = _settings.value.provider.shortLabel

        override suspend fun write(audio: ByteArray, mimeType: String, seconds: Double): OnlineVoice.Result {
            val s = _settings.value
            val service = VoiceService.of(s.provider)
                ?: return OnlineVoice.Result.Failed(tr("{0} does not take recordings, so your voice stays on the phone. To use this, pick another provider above.", s.provider.shortLabel))
            val key = vault.get(s.provider) ?: return OnlineVoice.Result.Failed(tr("Connect {0} in Assistant settings first.", s.provider.label))
            // In the controller's scope, so the cost is counted even if the person closes the screen before the text arrives.
            return scope.async {
                val result = withContext(Dispatchers.IO) {
                    voiceWriter.write(service, VoiceNote(audio, mimeType, seconds), I18n.replyLanguage(), I18n.locale.language, key, s.limits, ledger, livePrices)
                }
                when (result) {
                    is VoiceNoteResult.Success -> { record(result.usage); OnlineVoice.Result.Text(result.text) }
                    is VoiceNoteResult.Failure -> { result.usage?.let(::record); OnlineVoice.Result.Failed(result.message) }
                }
            }.await()
        }
    }

    /** With a provider that takes no recordings the phone does the work, whatever the switch says. */
    private fun voiceOnline(s: PlannerSettings, connected: Set<ProviderId>) =
        s.voiceOnline && s.provider in connected && VoiceService.of(s.provider) != null

    fun setVoiceOnline(on: Boolean) = update { it.copy(voiceOnline = on && it.provider in _connected.value && VoiceService.of(it.provider) != null) }

    // --- Attached files -------------------------------------------------------

    private val _files = MutableStateFlow<List<AiAttachment>>(emptyList())
    /** Photos and files for the next request. Only in memory: gone once the plan arrives or the app closes. */
    val files: StateFlow<List<AiAttachment>> = _files.asStateFlow()
    fun setFiles(list: List<AiAttachment>) { _files.value = list }

    // --- Planning ---------------------------------------------------------

    /** Worst-case cost of a request with the current settings, for the button caption. */
    fun estimate(text: String, horizon: Horizon): Double? {
        val s = _settings.value
        if (s.provider !in _connected.value) return null
        val choice = ProviderChoice(s.provider, s.model(), "")
        val prompt = planner.prompt(Planner.Request(text, horizon, planner.today(), attached(_info.value), _files.value), records.value, capabilities())
        return planner.worstCaseCost(choice, prompt, s.limits, livePrices, _files.value)
    }

    /** The full request as JSON for another AI chat; needs no provider or key. */
    suspend fun exportPrompt(text: String, horizon: Horizon): String = withContext(Dispatchers.IO) {
        val info = renderInfo()
        _info.value = info
        planner.exportPrompt(Planner.Request(text, horizon, planner.today(), attached(info), _files.value), records.value, capabilities())
    }

    fun generate(text: String, horizon: Horizon) {
        if (job?.isActive == true) return
        val s = _settings.value
        val files = _files.value
        val promptId = startPrompt(text, horizon, files)
        val key = vault.get(s.provider)
        if (key == null) {
            val why = tr("Connect {0} in Assistant settings first.", s.provider.label)
            _status.value = PlannerStatus.Error(why)
            endPrompt(promptId, PromptOutcome.FAILED, why)
            return
        }
        currentPrompt = promptId
        val choice = ProviderChoice(s.provider, s.model(), key)
        val request = Planner.Request(text, horizon, planner.today(), files = files)
        val snapshot = records.value
        val caps = capabilities()
        _status.value = PlannerStatus.Working(s.provider, choice.model, horizon)
        job = scope.launch {
            val result = withContext(Dispatchers.IO) {
                // Render again so the request carries the latest records, in the person's order and choice.
                val info = renderInfo()
                _info.value = info
                planner.plan(request.copy(attached = attached(info)), snapshot, caps, choice, s.limits, ledger, livePrices)
            }
            when (result) {
                is PlanResult.Success -> {
                    record(result.usage)
                    setOwnPlans(listOf(result.plan) + ownPlans)
                    // Sent files leave the box, so the next request does not carry (and pay for) them again.
                    _files.value = _files.value - files.toSet()
                    _status.value = PlannerStatus.Idle
                    endPrompt(promptId, PromptOutcome.DONE, planId = result.plan.id)
                }
                is PlanResult.Failure -> {
                    result.usage?.let(::record)
                    _status.value = PlannerStatus.Error(result.message)
                    endPrompt(promptId, PromptOutcome.FAILED, result.message)
                }
            }
            currentPrompt = null
        }
    }

    /** Stops waiting for the reply. The provider may still bill for it. */
    fun cancel() {
        job?.cancel()
        endPrompt(currentPrompt, PromptOutcome.CANCELLED)
        currentPrompt = null
        _status.value = PlannerStatus.Idle
    }

    fun dismissError() { if (_status.value is PlannerStatus.Error) _status.value = PlannerStatus.Idle }

    fun deletePlan(id: String) {
        setOwnPlans(ownPlans.filter { it.id != id })
        if (PlanContent.section.items.any { it.id == id }) ContentLibrary.removeItem(Sections.PLANS, id)
    }

    private fun mergedPlans(): List<Plan> {
        val own = ownPlans.map { it.id }.toSet()
        val received = PlanContent.section.items.filter { it.id !in own }
        // Own plans keep the order they were saved in.
        val list = if (received.isEmpty()) ownPlans else (ownPlans + received).sortedByDescending { it.createdEpochMs }
        return list.map { p -> runCatching { expand(p) }.getOrDefault(p) }
    }

    private fun setOwnPlans(list: List<Plan>) {
        ownPlans = list
        _plans.value = mergedPlans()
        savePlans()
    }

    fun isOwn(plan: Plan): Boolean = ownPlans.any { it.id == plan.id } || PlanContent.section.packOf(plan.id) == null

    private fun record(entry: UsageEntry) {
        ledger.add(entry)
        _usage.value = ledger.summary(System.currentTimeMillis())
        val list = ledger.entries.takeLast(5000)
        scope.launch(Dispatchers.IO) { usageFile.writeText(json.encodeToString(ListSerializer(UsageEntry.serializer()), list)) }
    }

    fun refreshUsage() { _usage.value = ledger.summary(System.currentTimeMillis()) }

    private fun savePlans() {
        val text = PlanParser.encodeList(ownPlans.take(MAX_PLANS))
        scope.launch(Dispatchers.IO) { plansFile.writeText(text) }
    }

    private fun loadUsage(): List<UsageEntry> = runCatching {
        json.decodeFromString(ListSerializer(UsageEntry.serializer()), usageFile.readText())
    }.getOrDefault(emptyList())

    // --- Settings -----------------------------------------------------------

    fun setProvider(p: ProviderId) = update { it.copy(provider = p) }

    fun setModel(p: ProviderId, model: String) {
        val m = model.trim()
        if (m.isNotEmpty()) update { it.copy(models = it.models + (p to m)) }
    }

    fun setLimits(l: UsageLimits) = update {
        it.copy(
            limits = l.copy(
                monthlyBudgetUsd = l.monthlyBudgetUsd.coerceIn(0.0, 1000.0),
                dailyRequests = l.dailyRequests.coerceIn(0, 500),
                maxOutputTokens = l.maxOutputTokens.coerceIn(UsageLimits.MIN_OUTPUT_TOKENS, UsageLimits.MAX_OUTPUT_TOKENS),
            ),
        )
    }

    fun setKey(p: ProviderId, key: String?) {
        vault.put(p, key)
        _connected.value = ProviderId.entries.filter { vault.has(it) }.toSet()
        // Sending recordings is a choice made with the key in place, never one left over from an earlier key or a restored backup.
        update { it.copy(voiceOnline = it.voiceOnline && (p != it.provider || key != null)) }
        // Connecting a provider when none was in use makes it the active one.
        if (key != null && _settings.value.provider !in (_connected.value - p)) setProvider(p)
    }

    /** Loads the model ids this key can use (and OpenRouter's prices). */
    fun refreshModels(p: ProviderId) {
        val key = vault.get(p) ?: return
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) { client.listModels(p, key) }
                _models.value = _models.value + (p to list.ids)
                if (list.prices.isNotEmpty()) _livePrices.value = _livePrices.value + list.prices
                saveModels()
                _message.value = tr("{0} models available on {1}.", list.ids.size, p.label)
            } catch (e: Exception) {
                _message.value = (e as? LlmException)?.message ?: tr("Could not load models: {0}", e.message)
            }
        }
    }

    private fun saveModels() {
        val models = _models.value
        val prices = _livePrices.value
        scope.launch(Dispatchers.IO) {
            val o = kotlinx.serialization.json.buildJsonObject {
                put("models", kotlinx.serialization.json.buildJsonObject {
                    models.forEach { (p, ids) -> put(p.name, kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) })) }
                })
                put("prices", kotlinx.serialization.json.buildJsonObject {
                    prices.forEach { (id, pr) -> put(id, kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive(pr.inputPerMTok), kotlinx.serialization.json.JsonPrimitive(pr.outputPerMTok)))) }
                })
            }
            runCatching { modelsFile.writeText(o.toString()) }
        }
    }

    private fun loadModels() = runCatching {
        val o = json.parseToJsonElement(modelsFile.readText()).jsonObject
        _models.value = o["models"]?.jsonObject.orEmpty().mapNotNull { (k, v) ->
            val p = runCatching { ProviderId.valueOf(k) }.getOrNull() ?: return@mapNotNull null
            p to v.jsonArray.map { it.jsonPrimitive.content }
        }.toMap()
        _livePrices.value = o["prices"]?.jsonObject.orEmpty().mapValues { (_, v) ->
            val a = v.jsonArray
            Price(a[0].jsonPrimitive.double, a[1].jsonPrimitive.double)
        }
    }

    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun update(change: (PlannerSettings) -> PlannerSettings) {
        val s = change(_settings.value)
        _settings.value = s
        prefs.edit()
            .putString(KEY_PROVIDER, s.provider.name)
            .putString(KEY_BUDGET, s.limits.monthlyBudgetUsd.toString())
            .putInt(KEY_DAILY, s.limits.dailyRequests)
            .putInt(KEY_MAX_OUT, s.limits.maxOutputTokens)
            .putBoolean(KEY_VOICE_ONLINE, s.voiceOnline)
            .remove(KEY_VOICE_GEMINI)
            .apply {
                s.models.forEach { (p, m) -> putString(KEY_MODEL + p.name, m) }
            }
            .apply()
    }

    private fun loadSettings(): PlannerSettings {
        val d = UsageLimits()
        val provider = prefs.getString(KEY_PROVIDER, null)?.let { runCatching { ProviderId.valueOf(it) }.getOrNull() } ?: ProviderId.ANTHROPIC
        // The switch used to mean Gemini, whatever made the plans. Agreeing to Gemini is not agreeing to another company.
        val voice = if (prefs.contains(KEY_VOICE_ONLINE)) prefs.getBoolean(KEY_VOICE_ONLINE, false)
            else provider == ProviderId.GEMINI && prefs.getBoolean(KEY_VOICE_GEMINI, false)
        return PlannerSettings(
            provider = provider,
            models = ProviderId.entries.associateWith { prefs.getString(KEY_MODEL + it.name, null) ?: it.defaultModel },
            limits = UsageLimits(
                monthlyBudgetUsd = prefs.getString(KEY_BUDGET, null)?.toDoubleOrNull() ?: d.monthlyBudgetUsd,
                dailyRequests = prefs.getInt(KEY_DAILY, d.dailyRequests),
                maxOutputTokens = prefs.getInt(KEY_MAX_OUT, d.maxOutputTokens),
            ),
            voiceOnline = voice && vault.has(provider),
        )
    }

    companion object {
        const val ID = app.fittrack.planner.LlmClient.ASSISTANT_ID

        /** What it saves, for backups (see [app.fittrack.plugin.SourcePlugin.dataFolders]). */
        val dataFolders get() = listOf(
            DataFolder(
                "planner", tr("AI plans"),
                files = listOf(
                    SavedFile("AI plans", Regex("plans\\.json"), ListSerializer(Plan.serializer()), Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }),
                    SavedFile("AI usage", Regex("usage\\.json"), ListSerializer(UsageEntry.serializer())),
                    SavedFile("AI prompts", Regex("prompts\\.json"), ListSerializer(PromptEntry.serializer())),
                ),
            ),
        )
        private const val MAX_PLANS = 50
        private const val KEY_PROVIDER = "provider"
        private const val KEY_MODEL = "model."
        private const val KEY_BUDGET = "monthly_budget_usd"
        private const val KEY_DAILY = "daily_requests"
        private const val KEY_MAX_OUT = "max_output_tokens"
        private const val KEY_VOICE_ONLINE = "voice_online"
        /** Until Dec 24 2026: the same switch, for Gemini only. */
        private const val KEY_VOICE_GEMINI = "voice_gemini"
        private const val KEY_INFO_ORDER = "info.order"
        private const val KEY_INFO_ON = "info.on"
        private const val KEY_INFO_OFF = "info.off"
    }
}
