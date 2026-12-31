package app.fittrack.pluginkit

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** A formula that cannot be read, worded for the plugin's author. */
class FormulaException(message: String) : Exception(message)

/**
 * The arithmetic a plugin file may contain, e.g. `max(0, met * effort - 1) * weightKg * minutes / 60`.
 *
 * It is all a plugin can compute with: numbers, named values, `+ - * / ( )`, comparisons
 * (1 when true, 0 when not) and the [functions] below. There are no loops, no assignments and no
 * access to anything, so a formula always ends and can do nothing but return a number.
 */
class Formula private constructor(val text: String, private val root: Node, /** Every named value it reads. */ val names: Set<String>) {
    fun interface Node { fun value(of: Map<String, Double>): Double }

    /** Null when a value is missing or the result is not a finite number (a division by zero, for example). */
    fun evaluate(values: Map<String, Double>): Double? =
        try { root.value(values).takeIf { it.isFinite() } } catch (_: NoSuchElementException) { null }

    companion object {
        const val MAX_LENGTH = 1000
        private const val MAX_DEPTH = 40

        /** Function name to the number of arguments it takes. */
        val functions: Map<String, IntRange> = mapOf(
            "min" to 2..8, "max" to 2..8, "clamp" to 3..3, "abs" to 1..1, "sqrt" to 1..1, "pow" to 2..2,
            "exp" to 1..1, "ln" to 1..1, "if" to 3..3, "and" to 2..8, "or" to 2..8, "not" to 1..1, "bit" to 2..2,
        )

        fun parse(text: String): Formula {
            if (text.isBlank()) throw FormulaException("the formula is empty")
            if (text.length > MAX_LENGTH) throw FormulaException("the formula is longer than $MAX_LENGTH characters")
            val p = Parser(text)
            return Formula(text, p.all(), p.names)
        }

        private fun truth(b: Boolean) = if (b) 1.0 else 0.0

        private fun call(name: String, a: List<Node>): Node = when (name) {
            "min" -> Node { v -> a.minOf { it.value(v) } }
            "max" -> Node { v -> a.maxOf { it.value(v) } }
            "clamp" -> Node { v -> min(max(a[0].value(v), a[1].value(v)), a[2].value(v)) }
            "abs" -> Node { v -> abs(a[0].value(v)) }
            "sqrt" -> Node { v -> sqrt(a[0].value(v)) }
            "pow" -> Node { v -> a[0].value(v).pow(a[1].value(v)) }
            "exp" -> Node { v -> exp(a[0].value(v)) }
            "ln" -> Node { v -> ln(a[0].value(v)) }
            "if" -> Node { v -> if (a[0].value(v) != 0.0) a[1].value(v) else a[2].value(v) }
            "and" -> Node { v -> truth(a.all { it.value(v) != 0.0 }) }
            "or" -> Node { v -> truth(a.any { it.value(v) != 0.0 }) }
            "not" -> Node { v -> truth(a[0].value(v) == 0.0) }
            "bit" -> Node { v -> ((a[0].value(v).toLong() shr a[1].value(v).toInt().coerceIn(0, 63)) and 1L).toDouble() }
            else -> error(name)
        }
    }

    private class Parser(private val s: String) {
        val names = LinkedHashSet<String>()
        private var i = 0
        private var depth = 0

        fun all(): Node {
            val n = comparison()
            skip()
            if (i < s.length) fail("did not expect \"${s[i]}\"")
            return n
        }

        private fun fail(what: String): Nothing = throw FormulaException("$what at character ${i + 1} of \"$s\"")
        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun eat(t: String): Boolean { skip(); return s.startsWith(t, i).also { if (it) i += t.length } }

        private fun comparison(): Node {
            // Every nested bracket, argument and minus sign comes through here or unary().
            if (++depth > MAX_DEPTH) fail("too many nested brackets")
            val a = sum()
            val op = listOf("<=", ">=", "==", "!=", "<", ">").firstOrNull { eat(it) }
            val out = if (op == null) a else {
                val b = sum()
                when (op) {
                    "<=" -> Node { truth(a.value(it) <= b.value(it)) }
                    ">=" -> Node { truth(a.value(it) >= b.value(it)) }
                    "==" -> Node { truth(a.value(it) == b.value(it)) }
                    "!=" -> Node { truth(a.value(it) != b.value(it)) }
                    "<" -> Node { truth(a.value(it) < b.value(it)) }
                    else -> Node { truth(a.value(it) > b.value(it)) }
                }
            }
            depth--
            return out
        }

        private fun sum(): Node {
            var a = product()
            while (true) {
                val l = a
                a = if (eat("+")) { val r = product(); Node { l.value(it) + r.value(it) } }
                else if (eat("-")) { val r = product(); Node { l.value(it) - r.value(it) } }
                else return l
            }
        }

        private fun product(): Node {
            var a = unary()
            while (true) {
                val l = a
                a = if (eat("*")) { val r = unary(); Node { l.value(it) * r.value(it) } }
                else if (eat("/")) { val r = unary(); Node { l.value(it) / r.value(it) } }
                else return l
            }
        }

        private fun unary(): Node {
            if (!eat("-")) return primary()
            if (++depth > MAX_DEPTH) fail("too many minus signs")
            val a = unary()
            depth--
            return Node { -a.value(it) }
        }

        private fun primary(): Node {
            skip()
            if (i >= s.length) fail("something is missing")
            val c = s[i]
            if (eat("(")) return comparison().also { if (!eat(")")) fail("a closing bracket is missing") }
            if (c.isAsciiDigit() || c == '.') {
                val from = i
                while (i < s.length && (s[i].isAsciiDigit() || s[i] == '.')) i++
                val n = s.substring(from, i).toDoubleOrNull() ?: fail("\"${s.substring(from, i)}\" is not a number")
                return Node { n }
            }
            if (!c.isAsciiLetter()) fail("did not expect \"$c\"")
            val from = i
            while (i < s.length && (s[i].isAsciiLetter() || s[i].isAsciiDigit() || s[i] == '_')) i++
            val name = s.substring(from, i)
            if (!eat("(")) {
                names += name
                return Node { it.getValue(name) }
            }
            val count = functions[name] ?: fail("there is no function $name()")
            val args = ArrayList<Node>()
            do args += comparison() while (eat(","))
            if (!eat(")")) fail("a closing bracket is missing")
            if (args.size !in count) fail("$name() takes ${if (count.first == count.last) "${count.first}" else "${count.first} to ${count.last}"} values, not ${args.size}")
            return call(name, args)
        }

        private fun Char.isAsciiDigit() = this in '0'..'9'
        private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'
    }
}
