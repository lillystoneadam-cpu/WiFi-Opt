package com.westhockey.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FormTest {
    private fun m(day: Long, h: String, a: String, hs: Int?, aw: Int?, venue: String? = null) =
        Match(h, a, null, null, day, null, venue, hs, aw, null)

    private val matches = listOf(
        m(1, "A", "B", 2, 0, "Ground A"),
        m(2, "C", "A", 1, 1),
        m(3, "A", "C", 0, 3, "Ground A"),
        m(4, "B", "C", 2, 2),
        m(5, "B", "A", 0, 1),
        m(9, "A", "B", null, null, "Other"),
    )

    @Test
    fun formTableRanksByRecentPoints() {
        val t = Form.table(listOf("A", "B", "C"), matches, games = 3)
        // A last 3 (newest first): W (at B), L (v C), D (at C) = 4 pts.
        val a = t.first { it.team == "A" }
        assertEquals(listOf('W', 'L', 'D'), a.results)
        assertEquals(4, a.points)
        // C: D v B, W at A, D v A = 5 pts, so C is top.
        assertEquals("C", t.first().team)
    }

    @Test
    fun streakAndVenue() {
        assertEquals("Won last game", Form.streak("A", matches))
        assertEquals("Ground A", Form.homeVenue("A", matches))
        assertEquals(1, Form.upcomingOf("A", matches, 6).size)
    }

    @Test
    fun tableFromResults() {
        val t = Parsers.tableFromResults(matches)
        assertEquals("A", t[0].team)
        assertEquals(7, t[0].points)
        assertEquals(3, t.size)
    }
}

class NamesTest {
    @Test
    fun clubMatching() {
        assertEquals(true, Names.statBelongsTo("Caradon 1", "Caradon HC"))
        assertEquals(true, Names.statBelongsTo("Bath Buccaneers Men's 2", "Bath Buccaneers Hockey Club"))
        assertEquals(false, Names.statBelongsTo("Bath Buccaneers 2", "Bristol HC"))
        assertEquals(true, Names.statBelongsTo("Clifton Robinsons M3", "Clifton Robinsons 3"))
        assertEquals("Premier Division", Names.shortDivisionName("West Open - Men's Premier Division"))
    }
}

class DiagnosticsTest {
    @Test
    fun reportSummarisesPage() {
        val html = """<html><head><title>West League</title></head><body>
            <a href="/competitions/2026-2027-1-adult-west-open---mens-group-2-west-open---mens-premier-division">Prem</a>
            <table><tr><th>Team</th><th>Pts</th></tr><tr><td>Bath</td><td>9</td></tr></table></body></html>"""
        val r = Diagnostics.report("https://west.englandhockey.co.uk/x", html, null)
        assertEquals(true, r.contains("Title: West League"))
        assertEquals(true, r.contains("divisions=1"))
        assertEquals(true, r.contains("Team | Pts"))
    }
}

class ListingPageTest {
    @Test
    fun divisionsUnderGenderHeadings() {
        val doc = Parsers.parse(
            """<div><h2>Open / Men's League 2026/27</h2><div class="list"><ul>
              <li><a href="/competitions/20938b45-e863-4cc9-837f-0ef4070fa397">Premier Division</a></li>
              <li><a href="/competitions/11111111-e863-4cc9-837f-0ef4070fa397">Division 2 West</a></li></ul></div>
              <h2>Women's Leagues 2026/27</h2><div class="list"><ul>
              <li><a href="/competitions/22222222-e863-4cc9-837f-0ef4070fa397">Premier Division</a></li></ul></div>
              <h2>Girls Leagues 2026/27</h2><ul><li><a href="/competitions/33333333-aaaa">U14 North</a></li></ul></div>""",
            "https://west.englandhockey.co.uk/competitions",
        )
        val d = Parsers.parseDivisions(doc)
        assertEquals(4, d.size)
        assertEquals(listOf(Gender.MEN, Gender.MEN, Gender.WOMEN, Gender.JUNIOR), d.map { it.gender })
        assertEquals("https://west.englandhockey.co.uk/competitions/20938b45-e863-4cc9-837f-0ef4070fa397", d[0].url)
        assertEquals("Women's Leagues 2026/27", d[2].group)
    }
}
