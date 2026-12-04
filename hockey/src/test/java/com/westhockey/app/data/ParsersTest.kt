package com.westhockey.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ParsersTest {
    private val today = LocalDate.of(2026, 12, 4)
    private fun doc(html: String) = Parsers.parse(html, "https://www.englandhockey.co.uk/competitions/x")

    @Test
    fun divisionsFromLeaguePage() {
        val d = doc(
            """
            <nav><a href="/competitions">Competitions</a></nav>
            <h2>Men</h2>
            <a href="https://www.englandhockey.co.uk/competitions/2026-2027-4714903-adult-west-open---mens-group-4716505-west-open---mens-piran-division-2">West Men's Piran Division 2</a>
            <a href="https://www.englandhockey.co.uk/competitions/2026-2027-4714903-adult-west-open---mens-group-4716500-west-open---mens-premier-division/table">Table</a>
            <a href="https://www.englandhockey.co.uk/competitions/2026-2027-4714904-adult-west-open---womens-group-4716600-west-open---womens-division-1-north">Women's Division 1 North</a>
            <a href="https://www.englandhockey.co.uk/competitions/2025-2026-1-adult-west-open---mens-group-2-west-open---mens-premier-division">Old season</a>
            """,
        )
        val divs = Parsers.parseDivisions(d)
        assertEquals(3, divs.size)
        val prem = divs.first()
        assertEquals(Gender.MEN, prem.gender)
        assertEquals(0, prem.tier)
        assertEquals("West Open - Men's Premier Division", prem.name)
        assertTrue(prem.url.endsWith("west-open---mens-premier-division"))
        assertEquals(Gender.WOMEN, divs.last().gender)
        assertEquals(1, divs.last().tier)
        assertEquals("Piran Division 2", Names.shortDivisionName("West Open - Men's Piran Division 2"))
    }

    @Test
    fun tableWithHeader() {
        val d = doc(
            """
            <table><thead><tr><th>Pos</th><th>Team</th><th>P</th><th>W</th><th>D</th><th>L</th><th>GF</th><th>GA</th><th>GD</th><th>Pts</th></tr></thead>
            <tbody>
            <tr><td>1</td><td><a href="/teams/bath-buccaneers-1-mens">Bath Buccaneers 1</a></td><td>10</td><td>8</td><td>1</td><td>1</td><td>30</td><td>10</td><td>+20</td><td>25</td></tr>
            <tr><td>2</td><td><a href="/teams/clifton-robinsons-2-mens">Clifton Robinsons 2</a></td><td>10</td><td>7</td><td>1</td><td>2</td><td>25</td><td>12</td><td>13</td><td>22</td></tr>
            </tbody></table>
            """,
        )
        val t = Parsers.parseTable(d)
        assertEquals(2, t.size)
        assertEquals("Bath Buccaneers 1", t[0].team)
        assertEquals(25, t[0].points)
        assertEquals(20, t[0].goalDifference)
        assertTrue(t[0].teamUrl!!.endsWith("/teams/bath-buccaneers-1-mens"))
        assertEquals(2, t[1].position)
    }

    @Test
    fun tableMadeOfDivs() {
        val d = doc(
            """
            <div class="standings">
              <div class="row header"><span>#</span><span>Team</span><span>Pld</span><span>W</span><span>D</span><span>L</span><span>F</span><span>A</span><span>+/-</span><span>Points</span></div>
              <div class="row"><span>1</span><span>Exeter 1</span><span>9</span><span>7</span><span>2</span><span>0</span><span>21</span><span>5</span><span>16</span><span>23</span></div>
              <div class="row"><span>2</span><span>Plymouth 1</span><span>9</span><span>5</span><span>2</span><span>2</span><span>18</span><span>9</span><span>9</span><span>17</span></div>
            </div>
            """,
        )
        val t = Parsers.parseTable(d)
        assertEquals(listOf("Exeter 1", "Plymouth 1"), t.map { it.team })
        assertEquals(17, t[1].points)
    }

    @Test
    fun fixturesWithTeamLinksAndDateHeadings() {
        val d = doc(
            """
            <h3>Saturday 29th November 2026</h3>
            <div class="fixture"><a href="/teams/bath-1">Bath 1</a> <span class="score">3 - 1</span> <a href="/teams/bristol-2">Bristol 2</a><span class="venue">Bath Uni Sports Training Village</span></div>
            <div class="fixture"><a href="/teams/exeter-1">Exeter 1</a> <span>P-P</span> <a href="/teams/plymouth-1">Plymouth 1</a></div>
            <h3>Sat 6 Dec</h3>
            <div class="fixture"><a href="/teams/bristol-2">Bristol 2</a> <span>14:30</span> <a href="/teams/exeter-1">Exeter 1</a></div>
            """,
        )
        val ms = Parsers.parseFixtures(d, today)
        assertEquals(3, ms.size)
        val played = ms.first { it.home == "Bath 1" }
        assertEquals(3, played.homeScore); assertEquals(1, played.awayScore)
        assertEquals(LocalDate.of(2026, 11, 29).toEpochDay(), played.epochDay)
        assertEquals("Bath Uni Sports Training Village", played.venue)
        val pp = ms.first { it.home == "Exeter 1" }
        assertNull(pp.homeScore)
        assertEquals("P-P", pp.status)
        val next = ms.first { it.home == "Bristol 2" }
        assertEquals("14:30", next.time)
        assertEquals(LocalDate.of(2026, 12, 6).toEpochDay(), next.epochDay)
        assertNull(next.homeScore)
        assertEquals('W', played.outcomeFor("Bath 1"))
        assertEquals('L', played.outcomeFor("bristol 2"))
    }

    @Test
    fun fixturesInPlainTable() {
        val d = doc(
            """
            <table>
            <tr><th>Date</th><th>Home</th><th></th><th>Away</th></tr>
            <tr><td>22/11/2026 12:00</td><td>Swindon 1</td><td>2 - 2</td><td>Cheltenham 1</td></tr>
            <tr><td>13/12/2026 13:30</td><td>Cheltenham 1</td><td>v</td><td>Swindon 1</td></tr>
            </table>
            """,
        )
        val ms = Parsers.parseFixtures(d, today)
        assertEquals(2, ms.size)
        assertEquals(2, ms[0].homeScore)
        assertEquals("12:00", ms[0].time)
        assertEquals('D', ms[0].outcomeFor("Swindon 1"))
        assertNull(ms[1].homeScore)
        assertEquals(LocalDate.of(2026, 12, 13).toEpochDay(), ms[1].epochDay)
    }

    @Test
    fun statsTablesFindGoalsAndAppearances() {
        val d = doc(
            """
            <h2>Top Goalscorers</h2>
            <table><tr><th>Player</th><th>Team</th><th>Goals</th></tr>
            <tr><td>Edward Dyer</td><td>Caradon HC</td><td>10</td></tr>
            <tr><td>Mark Gibbs</td><td>Penzance HC</td><td>12</td></tr></table>
            <h2>Top Appearances</h2>
            <table><tr><th>Player</th><th>Team</th><th>Apps</th></tr>
            <tr><td>Carl Jeffery</td><td>Caradon HC</td><td>9</td></tr></table>
            """,
        )
        val s = Parsers.parseStats(d)
        val goals = s.of(StatKind.GOALS)!!
        assertEquals("Mark Gibbs", goals.rows.first().player)
        assertEquals("Penzance HC", goals.rows.first().team)
        assertEquals(12, goals.rows.first().value)
        assertEquals(9, s.of(StatKind.APPEARANCES)!!.rows.single().value)
    }

    @Test
    fun teamInfoColoursAndGround() {
        val d = Parsers.parse(
            """
            <html><body><h1>Bath Buccaneers 1</h1>
            <dl><dt>Colours</dt><dd>Black and amber shirts, black shorts</dd>
            <dt>Venue</dt><dd>Team Bath Sports Training Village</dd></dl>
            <p>University of Bath, Claverton Down, Bath BA2 7AY</p>
            <a href="/clubs/bath-buccaneers">Club</a></body></html>
            """,
            "https://www.englandhockey.co.uk/teams/bath",
        )
        val info = Parsers.parseTeamInfo(d, "Bath Buccaneers 1")
        assertEquals("Black and amber shirts, black shorts", info.colours)
        assertEquals("Team Bath Sports Training Village", info.venueName)
        assertEquals("BA2 7AY", info.postcode)
        assertTrue(info.address!!.contains("Claverton"))
        assertNotNull(info.clubUrl)
    }

    @Test
    fun dateFormats() {
        assertEquals(LocalDate.of(2027, 1, 10), Parsers.findDate("Sun 10th Jan", today))
        assertEquals(LocalDate.of(2026, 9, 20), Parsers.findDate("20 September", today))
        assertEquals(LocalDate.of(2026, 12, 6), Parsers.findDate("2026-12-06T12:00", today))
        assertEquals(LocalDate.of(2026, 12, 6), Parsers.findDate("Dec 6, 2026", today))
    }
}
