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

class JsonDataTest {
    @Test
    fun sourcesAndDivisions() {
        val doc = Parsers.parse(
            """<h2>Women's Leagues 2026/27</h2><div data-module="competitions-group">
               <div data-url="https://ehdwapi.englandhockey.co.uk/api/competitiongroups/bd56" data-url-key="KEY1"></div></div>
               <h2>Open / Men's League 2026/27</h2><div data-url="https://ehdwapi.englandhockey.co.uk/api/competitiongroups/ac80"></div>""",
            "https://west.englandhockey.co.uk/competitions",
        )
        val src = JsonData.sources(doc)
        assertEquals(2, src.size)
        assertEquals("KEY1", src[1].key)
        assertEquals("Open / Men's League 2026/27", src[1].heading)

        val json = JsonData.parse(
            """{"Name":"Women's Leagues 2026/27","Id":"g1","Competitions":[
                 {"Name":"Premier Division","Slug":"2026-2027-1-adult-west-womens-group-2-west-womens-premier-division","Teams":[{"Name":"Bath 1","Id":"t1"}]},
                 {"Name":"Division 1 North","Slug":"2026-2027-1-adult-west-womens-group-3-west-womens-division-1-north"}]}""",
        )
        val d = JsonData.divisions(json, src[0].heading, "https://west.englandhockey.co.uk")
        assertEquals(2, d.size)
        assertEquals(Gender.WOMEN, d[0].gender)
        assertEquals("https://west.englandhockey.co.uk/competitions/2026-2027-1-adult-west-womens-group-2-west-womens-premier-division", d[0].url)
        assertEquals(1, d[1].tier)

        val byId = JsonData.divisions(JsonData.parse("""[{"id":"abc-123","title":"Premier"}]"""), "Open / Men's League", "https://west.englandhockey.co.uk")
        assertEquals("https://west.englandhockey.co.uk/competitions/abc-123", byId.single().url)
        assertEquals(Gender.MEN, byId.single().gender)
    }
}

class WestTableTest {
    @Test
    fun responsiveHeaders() {
        val doc = Parsers.parse(
            """<table><thead><tr><th></th><th>Team</th><th><span>P</span> <span>Played</span></th><th>W Won</th><th>D Drawn</th><th>L Lost</th>
            <th>F For</th><th>A Against</th><th>GD GD</th><th>P Points</th></tr></thead><tbody>
            <tr><td>1</td><td><a href="/teams/bourton---sherborne-w1-womens">Bourton &amp; Sherborne W1</a></td><td>9</td><td>8</td><td>0</td><td>1</td><td>35</td><td>6</td><td>29</td><td>24</td></tr>
            <tr><td>2</td><td><a href="/teams/gloucester-city-w4-womens">Gloucester City W4</a></td><td>8</td><td>7</td><td>1</td><td>0</td><td>40</td><td>6</td><td>34</td><td>22</td></tr>
            </tbody></table>""",
            "https://west.englandhockey.co.uk/competitions/0d6d19b5-5e4b-4322-824e-48b27d6910bd/table",
        )
        val t = Parsers.parseTable(doc)
        assertEquals(2, t.size)
        assertEquals("Bourton & Sherborne W1", t[0].team)
        assertEquals(9, t[0].played)
        assertEquals(35, t[0].goalsFor)
        assertEquals(24, t[0].points)
        assertEquals(2, t[1].position)
    }
}

class JsonTableFixturesTest {
    @Test
    fun tableFromService() {
        val json = JsonData.parse(
            """{"data":[{"standings":[
              {"position":2,"team":{"name":"Gloucester City W4","entityUrlSlug":"gloucester-city-w4-womens"},"played":8,"won":7,"drawn":1,"lost":0,"goalsFor":40,"goalsAgainst":6,"goalDifference":34,"points":22,"form":"WWWDW"},
              {"position":1,"team":{"name":"Bourton & Sherborne W1","entityUrlSlug":"bourton---sherborne-w1-womens"},"played":9,"won":8,"drawn":0,"lost":1,"goalsFor":35,"goalsAgainst":6,"goalDifference":29,"points":24}
            ]}]}""",
        )
        val t = JsonData.table(json)
        assertEquals(2, t.size)
        assertEquals("Bourton & Sherborne W1", t[0].team)
        assertEquals(24, t[0].points)
        assertEquals(40, t[1].goalsFor)
        assertEquals("https://west.englandhockey.co.uk/teams/bourton---sherborne-w1-womens", t[0].teamUrl)
    }

    @Test
    fun fixturesFromService() {
        val json = JsonData.parse(
            """{"pageNo":1,"data":[
              {"id":"m1","startDateTime":"2026-11-29T12:00:00Z","homeTeam":{"name":"Bath W1","entityUrlSlug":"bath-w1-womens"},"awayTeam":{"name":"Bristol W2"},
               "homeScore":3,"awayScore":1,"venue":{"name":"Bath Uni STV","postcode":"BA2 7AY"},"status":"Result"},
              {"id":"m2","startDateTime":"2026-12-06T14:30:00Z","homeTeamName":"Bristol W2","awayTeamName":"Bath W1","homeScore":null,"awayScore":null,"status":"Fixture"},
              {"id":"m3","startDateTime":"2026-12-06T14:30:00Z","homeTeamName":"Exeter W1","awayTeamName":"Truro W1","homeScore":0,"awayScore":0,"status":"Postponed"}
            ]}""",
        )
        val ms = JsonData.fixtures(json)
        assertEquals(3, ms.size)
        assertEquals("Bath W1", ms[0].home); assertEquals("Bristol W2", ms[0].away)
        assertEquals(3, ms[0].homeScore); assertEquals(1, ms[0].awayScore)
        assertEquals(java.time.LocalDate.of(2026, 11, 29).toEpochDay(), ms[0].epochDay)
        assertEquals("12:00", ms[0].time)
        assertEquals("Bath Uni STV", ms[0].venue)
        assertEquals(null, ms[1].homeScore)
        assertEquals("14:30", ms[1].time)
        assertEquals(null, ms[2].homeScore)
        assertEquals("Postponed", ms[2].status)
        assertEquals("c4edc6fa-4f61-4a35-875c-f874c553d230", JsonData.competitionId("https://west.englandhockey.co.uk/competitions/c4edc6fa-4f61-4a35-875c-f874c553d230"))
    }
}
