package app.fittrack.plugin

import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal val NothingOngoing: StateFlow<OngoingActivity?> = MutableStateFlow(null)

/** This state seen through [transform], always in step with it and without a scope of its own. */
fun <A, B> StateFlow<A>.view(transform: (A) -> B): StateFlow<B> = StateView(this, transform)

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class StateView<A, B>(private val source: StateFlow<A>, private val transform: (A) -> B) : StateFlow<B> {
    override val value: B get() = transform(source.value)
    override val replayCache: List<B> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<B>): Nothing {
        var last: Any? = Unset
        source.collect { v -> transform(v).let { if (it != last) { last = it; collector.emit(it) } } }
    }

    private object Unset
}
