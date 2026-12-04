package com.wifiopt.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelAdvisorTest {
    private fun ap2g(ch: Int, rssi: Int, ssid: String = "n$ch$rssi") =
        AccessPoint(ssid, "aa:$ch:$rssi", rssi, freqOf2g(ch))

    @Test fun channelMapping() {
        assertEquals(1, channelOf(2412)); assertEquals(6, channelOf(2437)); assertEquals(14, channelOf(2484))
        assertEquals(36, channelOf(5180)); assertEquals(165, channelOf(5825)); assertEquals(1, channelOf(5955))
        assertEquals(Band.GHZ_6, bandOf(5955))
    }

    @Test fun picksQuietest2g() {
        val aps = listOf(ap2g(1, -45), ap2g(1, -50), ap2g(6, -55), ap2g(11, -88))
        assertEquals(11, ChannelAdvisor.recommend2g(aps, null, null).bestChannel)
    }

    @Test fun ignoresOwnNetwork() {
        val aps = listOf(ap2g(11, -30, "Home"), ap2g(1, -60), ap2g(6, -60))
        val rec = ChannelAdvisor.recommend2g(aps, "Home", 11)
        assertEquals(11, rec.bestChannel)
        assertTrue(rec.summary.contains("already"))
    }

    @Test fun wide5gNetworkBlocksAllCoveredChannels() {
        // 80 MHz on 36-48 centred at 5210
        val wide = AccessPoint("x", "b", -50, 5180, widthMhz = 80, centerFreqMhz = 5210)
        val scores = ChannelAdvisor.score5g(listOf(wide), null).associateBy { it.channel }
        listOf(36, 40, 44, 48).forEach { assertTrue(scores[it]!!.congestion > 0) }
        assertEquals(0.0, scores[149]!!.congestion, 0.0)
        assertEquals(149, ChannelAdvisor.recommend5g(listOf(wide), null, null).bestChannel)
    }
}
