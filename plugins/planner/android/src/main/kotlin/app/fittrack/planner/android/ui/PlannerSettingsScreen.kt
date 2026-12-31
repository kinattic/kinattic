package app.fittrack.planner.android.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import app.fittrack.ui.ScrollToWanted
import app.fittrack.ui.findable
import app.fittrack.plugin.tr

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.planner.Pricing
import app.fittrack.planner.LlmClient
import app.fittrack.planner.Price
import app.fittrack.planner.ProviderId
import app.fittrack.planner.UsageLedger
import app.fittrack.planner.UsageLimits
import app.fittrack.planner.VoiceService
import app.fittrack.planner.android.PlannerController
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.Tag
import java.util.Locale

/**
 * Assistant settings in a bottom sheet like every other settings card: drag the handle down,
 * tap outside or press back to close it.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PlannerSettingsSheet(controller: PlannerController, onDismiss: () -> Unit, hostSettings: (@Composable () -> Unit)? = null) {
    app.fittrack.ui.FitSheet(onDismissRequest = onDismiss, containerColor = FitColors.Background) {
        PlannerSettingsScreen(controller, hostSettings)
    }
}

@Composable
fun PlannerSettingsScreen(controller: PlannerController, hostSettings: (@Composable () -> Unit)? = null) {
    val settings by controller.settings.collectAsStateWithLifecycle()
    val connected by controller.connected.collectAsStateWithLifecycle()
    val usage by controller.usage.collectAsStateWithLifecycle()
    val fetched by controller.models.collectAsStateWithLifecycle()
    val livePrices by controller.prices.collectAsStateWithLifecycle()
    val message by controller.message.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(message) {
        message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); controller.clearMessage() }
    }

    val list = rememberLazyListState()
    ScrollToWanted(PlannerController.ID, list)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(tr("Assistant settings"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 8.dp)) }

        item { SectionTitle(tr("AI provider"), Modifier.findable(tr("AI provider"))) }
        item {
            Text(
                tr("Pick the provider plans and quick imports (the ✦ boxes on New food, Quick add, New exercise, New routine and Add workouts) are made with. Each one uses its own sign-in: an API key from its developer console ") +
                    tr("(a ChatGPT, Claude or Gemini app subscription does not include API access). \"Get a key ›\" opens the page where you create one."),
                style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
            )
        }
        ProviderId.entries.forEach { p ->
            item(key = p.name) {
                ProviderCard(
                    provider = p,
                    selected = settings.provider == p,
                    connected = p in connected,
                    model = settings.model(p),
                    fetched = fetched[p].orEmpty(),
                    livePrices = livePrices,
                    controller = controller,
                )
            }
        }

        item { SectionTitle(tr("Voice input"), Modifier.findable(tr("Voice input"))) }
        item { VoiceCard(settings.voiceOnline, settings.provider, settings.provider in connected, controller::setVoiceOnline) }

        item { SectionTitle(tr("Spending limits"), Modifier.findable(tr("Spending limits"))) }
        item { LimitsCard(settings.limits, controller::setLimits) }

        item { SectionTitle(tr("Usage"), Modifier.findable(tr("Usage"))) }
        item {
            FitCard {
                StatRow {
                    Stat(tr("This month"), UsageLedger.usd(usage.costThisMonthUsd))
                    Stat(tr("Requests"), usage.requestsThisMonth.toString())
                    Stat(tr("Tokens"), compact(usage.tokensThisMonth))
                }
                Text(
                    tr("Costs are estimates from list prices and the token counts each provider reports. Your provider's billing page is the final word."),
                    style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                )
            }
        }

        item {
            FitCard(color = FitColors.CardRaised) {
                Text(tr("Privacy"), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr("When you ask for a plan, KinAttic sends your request plus a summary of what the app knows (age, sex, height, weight trend, ") +
                        tr("goals, the last 4 weeks of workouts, a 2-week food log summary) to the selected provider. A quick import sends only what you typed in its box (and, for a new routine, the names in your exercise catalog). ") +
                        tr("Where the provider offers it (Anthropic, OpenRouter, Gemini), it may search the web for the answer, which adds a small charge per search. Nothing is sent otherwise. ") +
                        tr("Speech is turned into text on this phone, unless you switch on your AI provider for voice input: then recordings go to the selected provider. ") +
                        tr("Keys are encrypted with the Android Keystore and stay on this phone."),
                    style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                )
            }
        }
        hostSettings?.let { item { FitCard { it() } } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Who writes out what is said into the microphone of the AI boxes: the phone, or the selected [provider]. */
@Composable
private fun VoiceCard(wanted: Boolean, provider: ProviderId, connected: Boolean, onChange: (Boolean) -> Unit) {
    val service = VoiceService.of(provider)
    val possible = connected && service != null
    val on = wanted && possible
    FitCard {
        if (!on) Text(
            tr("The microphone in the AI boxes uses this phone's own speech recognition: it is free and your voice stays on the phone."),
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
        Row(
            Modifier.fillMaxWidth().toggleable(on, enabled = possible, role = Role.Switch, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr("Use your AI provider for voice input"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(on, onCheckedChange = null, enabled = possible, colors = SwitchDefaults.colors(checkedTrackColor = FitColors.Planner))
        }
        Text(
            when {
                service == null -> tr("{0} does not take recordings, so your voice stays on the phone. To use this, pick another provider above.", provider.shortLabel)
                !connected -> tr("Connect an AI provider above to use this.")
                else -> tr("Sends each recording to {0} with your key, where {1} writes it out. Usually costs under a cent and counts as one request in your limits.", provider.shortLabel, service.modelLabel)
            },
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
    }
}

@Composable
private fun ProviderCard(provider: ProviderId, selected: Boolean, connected: Boolean, model: String, fetched: List<String>, livePrices: Map<String, Price>, controller: PlannerController) {
    var key by remember(provider) { mutableStateOf("") }
    FitCard(color = if (selected) FitColors.CardRaised else FitColors.Card) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = connected) { controller.setProvider(provider) }) {
            RadioButton(
                selected = selected, onClick = { controller.setProvider(provider) }, enabled = connected,
                colors = RadioButtonDefaults.colors(selectedColor = FitColors.Planner),
            )
            Text(provider.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Tag(if (connected) tr("Connected") else tr("Not connected"), if (connected) FitColors.Nutrition else FitColors.TextSecondary)
        }

        if (connected) {
            ModelPicker(provider, model, fetched, livePrices, onPick = { controller.setModel(provider, it) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { controller.refreshModels(provider) }) { Text(tr("Load my models")) }
                TextButton(onClick = { controller.setKey(provider, null) }) { Text(tr("Disconnect"), color = FitColors.TextSecondary) }
            }
        } else {
            OutlinedTextField(
                value = key, onValueChange = { key = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("API key")) },
                placeholder = { Text(provider.keyHint) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { controller.setKey(provider, key); key = "" },
                    enabled = key.length >= 8,
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner),
                ) { Text(tr("Save key")) }
                TextButton(onClick = { controller.openUrl(provider.keyConsoleUrl) }) { Text(tr("Get a key ›")) }
            }
        }
    }
}

@Composable
private fun ModelPicker(provider: ProviderId, model: String, fetched: List<String>, live: Map<String, Price>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    var customText by remember(model) { mutableStateOf(model) }
    val price = Pricing.priceOf(provider, model, live)
    val known = price !== Pricing.UNKNOWN
    fun priceText(id: String): String? {
        if (LlmClient.ModelSort.isFree(id, live)) return tr("Free")
        val pr = Pricing.priceOf(provider, id, live).takeIf { it !== Pricing.UNKNOWN } ?: return null
        return "\$${p(pr.inputPerMTok)} / \$${p(pr.outputPerMTok)}"
    }
    // Free models first, then the ones the app knows, then everything else the account offers.
    val free = fetched.filter { LlmClient.ModelSort.isFree(it, live) }
    val rest = fetched.filter { id -> id !in free && provider.models.none { it.id == id } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr("MODEL"), style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary)
        Box {
            Row(
                Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(modelLabel(provider, model), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (LlmClient.ModelSort.isFree(model, live)) tr("{0} · free", model)
                        else if (known) tr("{0} · \${1} in / \${2} out per 1M tokens", model, p(price.inputPerMTok), p(price.outputPerMTok))
                        else tr("{0} · price unknown, limits assume \${1} / \${2} per 1M", model, p(price.inputPerMTok), p(price.outputPerMTok)),
                        style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                    )
                }
                Text(tr("Change ▾"), color = FitColors.Planner)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
                free.forEach { id ->
                    DropdownMenuItem(text = { Text("$id  ·  ${tr("Free")}") }, onClick = { onPick(id); open = false })
                }
                provider.models.filter { it.id !in free }.forEach { m ->
                    DropdownMenuItem(
                        text = { Text("${m.label}  ·  ${priceText(m.id)}" + if (m.id == provider.defaultModel) tr("  (default)") else "") },
                        onClick = { onPick(m.id); open = false },
                    )
                }
                rest.forEach { id ->
                    DropdownMenuItem(text = { Text(priceText(id)?.let { "$id  ·  $it" } ?: id) }, onClick = { onPick(id); open = false })
                }
                DropdownMenuItem(text = { Text(tr("Other model id…")) }, onClick = { custom = true; open = false })
            }
        }
        if (custom) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(customText, { customText = it }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Model id")) })
                TextButton(onClick = { onPick(customText); custom = false }) { Text(tr("Use")) }
            }
        }
    }
}

@Composable
private fun LimitsCard(limits: UsageLimits, onChange: (UsageLimits) -> Unit) {
    var budget by remember(limits) { mutableStateOf(p(limits.monthlyBudgetUsd)) }
    var daily by remember(limits) { mutableStateOf(limits.dailyRequests.toString()) }
    var maxOut by remember(limits) { mutableStateOf(limits.maxOutputTokens.toString()) }
    val parsed = UsageLimits(
        monthlyBudgetUsd = budget.replace(',', '.').toDoubleOrNull() ?: -1.0,
        dailyRequests = daily.toIntOrNull() ?: -1,
        maxOutputTokens = maxOut.toIntOrNull() ?: -1,
    )
    val valid = parsed.monthlyBudgetUsd >= 0 && parsed.dailyRequests >= 0 && parsed.maxOutputTokens >= UsageLimits.MIN_OUTPUT_TOKENS
    FitCard {
        Text(
            tr("Before each request the assistant checks the daily count and that its worst-case cost (prompt plus the full output allowance) ") +
                tr("fits in what is left of the monthly budget. Defaults: \${0}/month, ", p(UsageLimits.DEFAULT_MONTHLY_BUDGET_USD)) +
                tr("{0} requests/day, {1} output tokens.", UsageLimits.DEFAULT_DAILY_REQUESTS, UsageLimits.DEFAULT_MAX_OUTPUT_TOKENS),
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(budget, { budget = it }, Modifier.weight(1f), singleLine = true, label = { Text(tr("USD / month")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(daily, { daily = it }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Requests / day")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        OutlinedTextField(maxOut, { maxOut = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Max output tokens per request")) },
            supportingText = { Text(tr("{0}–{1}. Month plans need about 10k or more.", UsageLimits.MIN_OUTPUT_TOKENS, UsageLimits.MAX_OUTPUT_TOKENS)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onChange(parsed) }, enabled = valid && parsed != limits,
                colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner)) { Text(tr("Save limits")) }
            TextButton(onClick = { onChange(UsageLimits()) }) { Text(tr("Reset to defaults")) }
        }
    }
}

private fun p(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(Locale.ROOT, "%.2f", v).trimEnd('0')

private fun compact(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", n / 1e6)
    n >= 1_000 -> String.format(Locale.ROOT, "%.0fk", n / 1e3)
    else -> n.toString()
}
