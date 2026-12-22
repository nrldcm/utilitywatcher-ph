package ph.utilitywatcher.core

import org.junit.jupiter.api.Test
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CoreTest {
    private val water = assertNotNull(Rates.water("230", listOf("25", "27", "30", "34.50")))
    private fun waterBill(m3: String) = Rates.estimate(Kind.WATER, water, m3.toBigDecimal())?.toPlainString()

    @Test fun perKwhFromBill() {
        assertEquals("13.4800", Rates.perKwh("2,696.00", "200"))
        assertNull(Rates.perKwh("100", "0"))
        assertNull(Rates.perKwh("abc", "10"))
    }

    @Test fun rateBounds() {
        assertEquals("13.4812", Rates.electric("13.4812")?.perKwh)
        listOf("", "0.5", "61", "-3", "1.23456").forEach { assertNull(Rates.electric(it), it) }
        assertNull(Rates.water("230", listOf("27", "25", "30", "34")))
        assertNull(Rates.water("230", listOf("25", "27", "30")))
    }

    @Test fun waterBrackets() {
        assertEquals("230.00", waterBill("0"))
        assertEquals("230.00", waterBill("10"))
        assertEquals("355.00", waterBill("15"))
        assertEquals("1050.00", waterBill("40"))
        assertEquals("1395.00", waterBill("50"))
    }

    @Test fun electricBill() = assertEquals("₱2,696.00", Rates.peso(Rates.estimate(Kind.ELECTRIC, Rate(perKwh = "13.48"), "200".toBigDecimal())!!))

    @Test fun pesoKeepsPrecision() {
        assertEquals("₱13.4812", Rates.peso("13.4812"))
        assertEquals("₱13.48", Rates.peso("13.4800"))
    }

    @Test fun periods() {
        assertEquals(listOf("2026-01", "2025-12"), Periods.recent(2, YearMonth.of(2026, 1)))
        assertEquals("Dec 2026", Periods.label("2026-12"))
    }

    @Test fun levels() {
        assertEquals(Level.NEWCOMER, Level.of(-5))
        assertEquals(Level.HELPER, Level.of(25))
        assertEquals(Level.CHAMPION, Level.of(99_999))
        assertEquals(1f, Level.CHAMPION.progress(2000))
        assertEquals(0f, Level.NEWCOMER.progress(-5))
    }

    @Test fun search() {
        fun u(id: String, kind: Kind, code: String?, name: String, area: String) = Utility(id, kind, code, name, "Region XI", area)
        val all = listOf(
            u("daneco", Kind.ELECTRIC, "DANECO", "Davao del Norte Electric Cooperative", "Davao del Norte"),
            u("tagum", Kind.WATER, null, "Tagum Water District", "Tagum City"),
            u("dasma", Kind.WATER, null, "Dasmariñas Water District", "Cavite"),
        )
        assertEquals(listOf("tagum"), UtilitySearch.filter(all, Kind.WATER, "tagum").map { it.id })
        assertEquals(listOf("dasma"), UtilitySearch.filter(all, Kind.WATER, "dasmarinas").map { it.id })
        assertEquals(2, UtilitySearch.filter(all, Kind.WATER, "").size)
    }

    /** Shape the API really sends, including a field this version does not know. */
    @Test fun parsesApi() {
        val json = """{"items":[{"id":"tagum-water-district","kind":"water","code":null,"name":"Tagum Water District","region":"Region XI",
            "area":"Tagum City","pending":1,"future":true,"latest":{"period":"2026-12","rate":{"minimum":"230.00","tiers":["25.00","27.00","30.00","34.50"]},"people":3}}]}"""
        val u = ApiJson.decodeFromString<Items<Utility>>(json).items.single()
        assertEquals("₱230.00", Rates.headline(u.latest!!.rate))
        val sent = ApiJson.encodeToString(NewContribution.serializer(), NewContribution("daneco", "2026-12", Rate(perKwh = "13.48"), Source.OFFICIAL_POST))
        assertEquals("""{"utilityId":"daneco","period":"2026-12","rate":{"perKwh":"13.48"},"source":"official_post"}""", sent)
    }
}
