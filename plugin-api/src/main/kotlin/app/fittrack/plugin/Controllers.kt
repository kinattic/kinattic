package app.fittrack.plugin

/**
 * Controllers and sports, from plugin API 12 on. A controller only says which buttons it has and when one goes
 * down and comes up. The app tells a press, a long press and a double press apart. Each sport lists its own
 * actions ([SportActions]), and the person links buttons to them in that sport's settings ("Controller
 * buttons"). While a workout listens ([SensorHub.listen]), the hub sends it its own actions ([SensorHub.actions]).
 * Neither side knows the other. docs/plugin-api.md, "Controllers and sport actions", is the contract.
 */
enum class Gesture { PRESS, LONG, DOUBLE }

/** A button of a controller. [key] is its name in the code and in saved mappings, [label] what the person sees. */
data class ControllerButton(val key: String, val label: String)

/**
 * A button event, after press, long press and double press were told apart. [controller] is the name it registered
 * under. A mapping can name the button of every device of that controller ([key]) or of this one device only
 * ([deviceKey]), for people with two of the same kind.
 */
data class ButtonEvent(val controller: String, val address: String, val deviceName: String, val button: String, val gesture: Gesture) {
    val key: String get() = key(controller, button, gesture)
    val deviceKey: String get() = key(device(controller, address), button, gesture)
    /** Every key a mapping may name this event by, the one device first. */
    val keys: List<String> get() = listOf(deviceKey, key)

    companion object {
        /** How a mapping names a button event: never change it, mappings are saved by it. */
        fun key(controller: String, button: String, gesture: Gesture) = "$controller/$button/${gesture.name}"

        /** The controller part of a key that names one device of a controller. */
        fun device(controller: String, address: String) = "$controller@$address"

        /** The controller and, for a key that names one device, its address. */
        fun split(controller: String): Pair<String, String?> =
            if ('@' in controller) controller.substringBefore('@') to controller.substringAfter('@') else controller to null

        fun parse(key: String): Triple<String, String, Gesture>? {
            val g = key.substringAfterLast('/', "")
            val rest = key.substringBeforeLast('/', "")
            val controller = rest.substringBeforeLast('/', "")
            val button = rest.substringAfterLast('/', "")
            val gesture = Gesture.entries.firstOrNull { it.name == g } ?: return null
            return if (controller.isEmpty() || button.isEmpty()) null else Triple(controller, button, gesture)
        }
    }
}

/**
 * One thing a sport does when a linked button is pressed. [id] is saved in mappings: never rename it. [label] is
 * English and goes through [tr] when shown. How far an action goes (power, weight, rest) is a setting of the sport
 * itself, the same one its own screen uses, never of the controller.
 */
data class SportAction(val id: String, val label: String)


/** The actions of one sport. [sport] names its mapping, [title] heads its list when one page has several. */
data class SportActions(val sport: String, val title: String, val actions: List<SportAction>)

/** A linked button was pressed while [sport] listens: do [action]. */
data class ActionPress(val sport: String, val action: String, val deviceName: String)

/** The ids that older plugin files and the commands of API 7 to 11 turn into, so their buttons keep working. */
object CommonActions {
    const val POWER_UP = "power_up"
    const val POWER_DOWN = "power_down"
    const val PAUSE = "pause"

    fun of(control: WorkoutControl): String = when (control) {
        WorkoutControl.POWER_UP -> POWER_UP
        WorkoutControl.POWER_DOWN -> POWER_DOWN
        WorkoutControl.PAUSE -> PAUSE
    }
}

/**
 * Tells press, long press and double press apart for the buttons of one device, without delaying what needs no
 * waiting: a button with only a press linked fires as it goes down. [needs] says which gestures matter for a button
 * right now; [schedule] runs a task after some milliseconds and returns what cancels it. Not thread safe.
 */
class ButtonGestures(
    private val needs: (button: String) -> Set<Gesture>,
    private val schedule: (ms: Long, task: () -> Unit) -> (() -> Unit),
    private val emit: (button: String, gesture: Gesture) -> Unit,
) {
    private class State {
        var down = false
        var used = false
        var long: (() -> Unit)? = null
        var waiting: (() -> Unit)? = null
    }

    private val states = HashMap<String, State>()

    fun down(button: String) {
        val s = states.getOrPut(button) { State() }
        if (s.down) return
        s.down = true
        s.used = false
        val need = needs(button)
        if (Gesture.LONG !in need && Gesture.DOUBLE !in need) {
            s.used = true
            emit(button, Gesture.PRESS)
            return
        }
        if (Gesture.LONG in need) s.long = schedule(LONG_MS) { if (s.down && !s.used) { s.used = true; s.waiting?.let { cancel -> cancel(); s.waiting = null; emit(button, Gesture.PRESS) }; emit(button, Gesture.LONG) } }
    }

    fun up(button: String) {
        val s = states[button] ?: return
        if (!s.down) return
        s.down = false
        s.long?.invoke(); s.long = null
        if (s.used) return
        if (Gesture.DOUBLE !in needs(button)) { emit(button, Gesture.PRESS); return }
        val first = s.waiting
        if (first != null) {
            first(); s.waiting = null
            emit(button, Gesture.DOUBLE)
        } else {
            s.waiting = schedule(DOUBLE_MS) { s.waiting = null; emit(button, Gesture.PRESS) }
        }
    }

    /** A device that only reports presses, not when a button comes up. */
    fun tap(button: String) { down(button); up(button) }

    companion object {
        /** Held this long it is a long press. */
        const val LONG_MS = 600L
        /** A second press within this time makes a double press. */
        const val DOUBLE_MS = 350L
    }
}
