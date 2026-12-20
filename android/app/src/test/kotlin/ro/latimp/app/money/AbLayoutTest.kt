package ro.latimp.app.money

import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.latimp.core.Money

/** `abLayout` (q8j): așezarea țintă a bulelor, fără Compose. */
class AbLayoutTest {
    private fun cat(k: String, vararg v: Double) = Money.Cat(k, v.mapIndexed { i, x -> Money.Pay("$k$i", "p$i", x, false, "") }, v.sum())
    private val w = 360.0

    private fun inside(l: Layout, id: String, lim: Double) = l.nodes.getValue(id).let { hypot(it.x - w / 2, it.y - w / 2) + it.r <= lim + 1e-6 }

    @Test fun singleCategoryFitsAndIsFinite() {
        val l = abLayout(listOf(cat("str", 10.0)), null, w)
        val t = l.nodes.getValue("str")
        assertTrue(t.x.isFinite() && t.y.isFinite() && t.r.isFinite() && t.r > 0)
        assertTrue(inside(l, "str", w / 2))
    }

    @Test fun singlePaymentFitsInOpenCategory() {
        val l = abLayout(listOf(cat("str", 10.0), cat("muz", 5.0)), "str", w)
        val t = l.nodes.getValue("str:str0")
        assertTrue(t.show && t.r.isFinite() && hypot(t.x - w / 2, t.y - w / 2 * .96) + t.r <= w / 2 * .62 + 1e-6)
    }

    @Test fun openCategoryHidesParentAndShrinksOthers() {
        val l = abLayout(listOf(cat("str", 30.0, 10.0), cat("muz", 5.0), cat("fac", 3.0)), "str", w)
        assertEquals(false, l.nodes.getValue("str").show)
        assertEquals(17.0, l.nodes.getValue("muz").r, 0.0)
        assertTrue(l.nodes.values.all { it.x.isFinite() && it.y.isFinite() && it.r.isFinite() })
        assertTrue(l.nodes.getValue("muz").x in 0.0..w && l.nodes.getValue("fac").y in 0.0..w) // pe margine, în figură
    }

    @Test fun unknownOpenCategoryFallsBackToAll() {
        val l = abLayout(listOf(cat("str", 10.0), cat("muz", 5.0)), "zzz", w)
        assertEquals(setOf("str", "muz"), l.nodes.keys)
        assertTrue(l.nodes.values.all { it.show })
    }

    @Test fun emptyHasNoNodes() { assertTrue(abLayout(emptyList(), null, w).nodes.isEmpty()) }
}
