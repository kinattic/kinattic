package app.fittrack.scale.android

import app.fittrack.plugin.DataKind
import app.fittrack.scale.android.ui.ScaleScreen
import app.fittrack.ui.PluginUiHost
import app.fittrack.ui.PluginScreens
import androidx.compose.runtime.Composable
import app.fittrack.insights.DashboardBuilder
import app.fittrack.insights.Records
import app.fittrack.plugin.I18n
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.StartButton
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.scale.ScaleProtocol
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.HostState
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.Capability
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.shared.android.WeighInPlugin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Smart scale source plugin for Renpho's Bluetooth scales (ES-CS20M / "ES-20M" family and
 * siblings). Each weigh-in becomes a BODY_WEIGHT sample, plus BODY_FAT when the scale measured
 * impedance and a body profile exists, so the dashboard and projections pick it up.
 */
class ScalePlugin(private val appContext: Context) : WeighInPlugin, PluginScreens {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Smart scale"),
        version = VERSION,
        description = tr("Weigh-ins from a Renpho Bluetooth scale (ES-CS20M family): weight and body fat."),
        produces = setOf(Metric.BODY_WEIGHT, Metric.BODY_FAT),
        capabilities = setOf(Capability.BLUETOOTH),
        reads = setOf(DataKind.BODY),
        roles = setOf(PluginRole.SOURCE),
        look = PluginLook("scale", light = "#0A6C8C", dark = "#3CC8F0", gradient = "#0F6E94" to "#3257D6"),
        brings = tr("Weigh-ins from your scale"),
        collects = tr("Weight, body fat"),
        tab = WeighInPlugin.TAB,
        start = StartButton("scale", tr("Weigh in"), tr("Smart scale"), widget = 5 to tr("Weigh in")),
    )

    override fun status(records: List<Record>) = pairedScale.value?.let {
        PluginStatus(PluginStatus.State.READY, tr("{0} · weighs in whenever the app is open", it), tr("Manage"))
    } ?: PluginStatus(PluginStatus.State.NEEDED, tr("Pair your scale"), tr("Pair"))

    override fun homeNumbers(records: List<Record>, nowMs: Long): CardNumbers {
        val w = DashboardBuilder().weightStatus(Records.weighIns(records), Records.latestGoal(records, Metric.BODY_WEIGHT), emptyList(), nowMs)
        fun kg(v: Double) = String.format(I18n.locale, "%.1f", v)
        return CardNumbers(
            listOf(
                CardStat(tr("Weight"), w?.currentKg?.let(::kg), "kg"),
                CardStat(tr("Per week"), w?.trendKgPerWeek?.let { (if (it > 0) "+" else "") + kg(it) }, "kg"),
                CardStat(tr("Goal"), w?.goal?.targetValue?.let(::kg), "kg"),
            ),
            w?.progress,
        )
    }

    override val changes: Flow<Any?> get() = pairedScale

    lateinit var controller: ScaleController
        private set
    private var context: PluginContext? = null

    override val pairedScale: StateFlow<String?> get() = controller.pairedName
    override val weighIns: Flow<Double> get() = controller.weighIns

    val isAttached: Boolean get() = context != null

    override val options get() = controller.paired.value?.takeIf { it.protocol != ScaleProtocol.AABB }?.let {
        PluginOptions(tr("Smart scale"), listOf(PluginOption(tr("Scale display"), "kg / lb", tr("units weight kg lb"))))
    }

    override val promptInfo: List<PromptInfo>
        get() = listOf(PromptInfo(ID, "composition", tr("Body composition"), tr("Latest body fat, muscle, water and more, and the change in 30 days"), text = PromptTexts()::bodyComposition))

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        controller = ScaleController(
            context = appContext,
            settings = context.settings(),
            records = context.records,
            emit = context::emit,
            retract = context::retract,
            pluginId = ID,
            pluginVersion = VERSION,
            log = context::log,
        )
    }

    /** The scale only advertises while someone stands on it, so listen whenever the app is visible. */
    override fun onHostState(state: HostState) = controller.setForeground(state.visible && state.enabled)

    override fun detach() {
        if (context == null) return
        controller.setForeground(false)
        context = null
    }

    override val pluginId: String get() = ID

    override val page: @Composable (PluginUiHost) -> Unit = { host -> ScaleScreen(controller, host.records) { host.switches(listOf(ID)) } }

    companion object {
        const val ID = "app.fittrack.source.scale"
        const val VERSION = "0.1.0"
    }
}
