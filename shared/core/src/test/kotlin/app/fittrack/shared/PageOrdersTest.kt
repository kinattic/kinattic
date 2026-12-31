package app.fittrack.shared

import app.fittrack.plugin.PluginSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class PageOrdersTest {
    private val kept = HashMap<String, String?>()
    private val settings = object : PluginSettings {
        override fun getString(key: String) = kept[key]
        override fun putString(key: String, value: String?) { kept[key] = value }
    }
    private val orders = PageOrders(settings)
    private fun ids(s: String) = s.map { it.toString() }

    @Test fun `without a move everything stays where the app puts it`() = assertEquals(ids("abc"), orders.arrange("p", ids("abc")))

    @Test fun `a move is kept for the next start, per page`() {
        orders.save("p", ids("abc"), ids("cab"))
        assertEquals(ids("cab"), PageOrders(settings).arrange("p", ids("abc")))
        assertEquals(ids("abc"), orders.arrange("q", ids("abc")))
    }

    @Test fun `something new shows up next to what it normally follows`() {
        orders.save("p", ids("abc"), ids("cab"))
        assertEquals(ids("caxb"), orders.arrange("p", ids("axbc")))
        assertEquals(ids("ycab"), orders.arrange("p", ids("yabc")))
    }

    @Test fun `what is not on the page keeps its place`() {
        orders.save("p", ids("abcd"), ids("dcba"))
        assertEquals(ids("dba"), orders.arrange("p", ids("abd")))
        orders.save("p", ids("abd"), ids("abd")) // c is away while the others move
        assertEquals(ids("acbd"), orders.arrange("p", ids("abcd")))
    }

    @Test fun `moving within the first few of a long list leaves the rest alone`() {
        orders.save("p", ids("abcdef"), ids("bca"))
        assertEquals(ids("bcadef"), orders.arrange("p", ids("abcdef")))
    }
}
