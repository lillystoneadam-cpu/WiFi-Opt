package com.lillystone.under30

import com.lillystone.under30.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ScanTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun leg(a: String, b: String, city: String, cc: String, date: String) =
        """{"departureAirport":{"iataCode":"$a","name":"$a name"},"arrivalAirport":{"countryName":"Spain","iataCode":"$b","name":"$b name","city":{"name":"$city","countryCode":"$cc"}},"departureDate":"${date}T16:15:00"}"""
    private fun answer(price: Double, cur: String = "GBP") =
        """{"fares":[{"outbound":${leg("BRS", "ALC", "Alicante", "es", "2027-02-27")},"inbound":${leg("ALC", "BRS", "Bristol", "gb", "2027-03-04")},"summary":{"price":{"value":$price,"currencyCode":"$cur"}}}]}"""
    private fun deals(text: String, ret: Boolean = true) = FeedParser.parse(JSONObject().put("deals", Scan.parse(text, ret, today)).toString()).deals
    private fun filter(max: Int = 80, nights: String = "3-5", to: String = "C:ES", ret: Boolean = true) = ScanFilter(ret, nights, "BRS", to, max, setOf("GB", "FR"))

    @Test fun returnFareIsReadWithNightsAndTotal() {
        val d = deals(answer(29.98)).single()
        assertTrue(d.isReturn); assertEquals(5, d.nights); assertEquals(29.98, d.price, 0.001)
        assertEquals("ES", d.cc); assertTrue(d.sourceUrl.contains("dateIn=2027-03-04&") && d.sourceUrl.contains("isReturn=true"))
    }
    @Test fun filtersApply() {
        val d = deals(answer(29.98)).single()
        assertTrue(filter().matches(d))
        assertFalse(filter(max = 20).matches(d))
        assertFalse(filter(nights = "6-8").matches(d))
        assertFalse(filter(to = "C:PT").matches(d))
        assertFalse(filter(ret = false).matches(d))
    }
    @Test fun otherCurrenciesAreDropped() = assertTrue(deals(answer(29.98, "EUR")).isEmpty())
    @Test fun returnsGoUpTo250AndOneWaysTo100() {
        assertTrue(FeedParser.isLive(deals(answer(249.0)).single(), today = today))
        assertFalse(FeedParser.isLive(deals(answer(251.0)).single(), today = today))
        assertFalse(FeedParser.isLive(deals(answer(101.0), false).single(), today = today))
        assertEquals(250, FeedParser.RETURN_TIERS.last())
    }
    @Test fun urlCarriesTheFilters() {
        val u = Scan.url("BRS", filter(), today)
        listOf("roundTripFares", "durationFrom=3&durationTo=5", "arrivalCountryCode=es", "priceValueTo=80", "currency=GBP", "outboundDepartureDateTo=2027-10-22").forEach { assertTrue(it, u.contains(it)) }
        val o = Scan.url("BRS", filter(ret = false, to = "ALL"), today)
        assertTrue(o.contains("oneWayFares")); assertFalse(o.contains("duration")); assertFalse(o.contains("arrivalCountry"))
    }
    @Test fun scannedFareReplacesListedRyanairFareOnly() {
        val s = deals(answer(20.0), false).single()
        val old = s.copy(id = "a", price = 15.0, fact = "A fact", scene = "beach")
        val other = old.copy(id = "b", airline = "easyJet")
        val m = Scan.merge(Feed(today, listOf(old, other)), listOf(s))!!.deals
        assertEquals(setOf("b", s.id), m.map { it.id }.toSet())
        assertEquals("A fact", m.first { it.id == s.id }.fact)
    }
    @Test fun oldFeedEntriesStayOneWay() {
        val d = FeedParser.parse("""{"deals":[{"from":"BRS","to":"ALC","city":"Alicante","price":13}]}""").deals.single()
        assertFalse(d.isReturn); assertNull(d.nights)
    }

    /** A pretend fare service with 25 places in Spain and 1 in Portugal, that caps returns at 20 like the real one. */
    @Test fun returnsPastTheCapAreStillFound() = runBlocking {
        val spain = (0 until 25).map { "S" + ('A' + it / 5) + ('A' + it % 5) }
        fun fares(codes: List<String>, ret: Boolean) = codes.take(if (ret) 20 else 99).joinToString(",") { c ->
            val cc = if (c == "FAO") "pt" else "es"
            """{"outbound":${leg("BRS", c, c, cc, "2027-02-27")}${if (ret) ""","inbound":${leg(c, "BRS", "Bristol", "gb", "2027-03-04")}""" else ""},"summary":{"price":{"value":30,"currencyCode":"GBP"}}}"""
        }
        var calls = 0
        val get: suspend (String) -> String? = { u ->
            calls++
            val codes = when {
                "arrivalAirportIataCode=" in u -> listOf(u.substringAfter("arrivalAirportIataCode=").take(3))
                "arrivalCountryCode=es" in u -> spain
                "arrivalCountryCode=pt" in u -> listOf("FAO")
                else -> spain + "FAO"
            }
            val ret = "roundTrip" in u
            """{"fares":[${fares(codes, ret)}],"nextPage":${if (ret && codes.size > 20) "1" else "null"}}"""
        }
        val a = Scan.search("BRS", filter(to = "ALL"), today, get)
        assertTrue(a.complete)
        assertEquals((spain + "FAO").toSet(), (0 until a.fares.length()).map { a.fares.getJSONObject(it).getString("to") }.toSet())
        assertEquals(1 + 2 + 5, calls)
        val broken = Scan.search("BRS", filter(to = "ALL"), today) { u -> if ("arrivalCountryCode=pt" in u) null else get(u) }
        assertTrue(broken.reached); assertFalse(broken.complete)
    }
}
