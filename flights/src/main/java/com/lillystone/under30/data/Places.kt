package com.lillystone.under30.data

/**
 * Map positions by IATA code: departure airports, and the city each budget destination airport serves.
 * A deal can carry its own lat/lon in the feed; this table is the fallback.
 */
object Places {
    private val coords: Map<String, Pair<Double, Double>> = mapOf(
        // Departures
        "BRS" to (51.382 to -2.719), "BHX" to (52.452 to -1.743), "STN" to (51.885 to 0.235), "LTN" to (51.875 to -0.368),
        "LGW" to (51.153 to -0.182), "LHR" to (51.470 to -0.454), "SEN" to (51.571 to 0.696), "LCY" to (51.505 to 0.055),
        // Spain and islands
        "ALC" to (38.345 to -0.481), "LEI" to (36.834 to -2.464), "AGP" to (36.721 to -4.421), "BCN" to (41.387 to 2.170), "MAD" to (40.417 to -3.704),
        "VLC" to (39.470 to -0.376), "PMI" to (39.570 to 2.650), "IBZ" to (38.907 to 1.432), "SVQ" to (37.389 to -5.984),
        "GRO" to (41.979 to 2.821), "REU" to (41.156 to 1.107), "BIO" to (43.263 to -2.935), "SDR" to (43.462 to -3.810),
        "SCQ" to (42.878 to -8.544), "TFS" to (28.052 to -16.716), "TFN" to (28.463 to -16.251), "ACE" to (28.963 to -13.548),
        "FUE" to (28.500 to -13.862), "LPA" to (28.124 to -15.430), "MAH" to (39.889 to 4.265), "CDT" to (39.986 to -0.051),
        // Portugal
        "FAO" to (37.019 to -7.930), "LIS" to (38.722 to -9.139), "OPO" to (41.150 to -8.611), "FNC" to (32.650 to -16.908),
        // Ireland
        "DUB" to (53.349 to -6.260), "ORK" to (51.898 to -8.475), "SNN" to (52.668 to -8.630), "NOC" to (53.910 to -8.818), "KIR" to (52.059 to -9.504),
        // Benelux, Germany, Alps
        "AMS" to (52.370 to 4.895), "EIN" to (51.441 to 5.478), "RTM" to (51.924 to 4.478), "BRU" to (50.850 to 4.352), "CRL" to (50.411 to 4.444),
        "LUX" to (49.611 to 6.130), "BER" to (52.520 to 13.405), "HAM" to (53.551 to 9.994), "MUC" to (48.137 to 11.576), "CGN" to (50.938 to 6.960),
        "DUS" to (51.227 to 6.773), "NRN" to (51.227 to 6.773), "FMM" to (47.988 to 10.181), "HHN" to (50.110 to 8.682), "FRA" to (50.110 to 8.682),
        "GVA" to (46.204 to 6.143), "BSL" to (47.560 to 7.588), "ZRH" to (47.377 to 8.540), "INN" to (47.269 to 11.404), "SZG" to (47.809 to 13.055), "VIE" to (48.208 to 16.373),
        // Nordics and Baltics
        "CPH" to (55.676 to 12.568), "BLL" to (55.709 to 9.536), "AAR" to (56.163 to 10.204), "OSL" to (59.913 to 10.752), "TRF" to (59.913 to 10.752),
        "ARN" to (59.329 to 18.069), "NYO" to (59.329 to 18.069), "GOT" to (57.709 to 11.975), "HEL" to (60.170 to 24.938), "KEF" to (64.146 to -21.942),
        "RIX" to (56.950 to 24.105), "VNO" to (54.687 to 25.280), "KUN" to (54.898 to 23.904), "TLL" to (59.437 to 24.754),
        // Poland, Czechia, Hungary, Slovakia
        "KRK" to (50.065 to 19.945), "POZ" to (52.406 to 16.925), "BZG" to (53.123 to 18.008), "WAW" to (52.230 to 21.012), "WMI" to (52.230 to 21.012),
        "GDN" to (54.352 to 18.646), "WRO" to (51.108 to 17.039), "KTW" to (50.264 to 19.024), "LUZ" to (51.246 to 22.568), "RZE" to (50.041 to 21.999),
        "SZZ" to (53.428 to 14.553), "LCJ" to (51.759 to 19.456), "PRG" to (50.075 to 14.438), "BUD" to (47.498 to 19.040), "BTS" to (48.148 to 17.107), "KSC" to (48.716 to 21.261),
        // Balkans, Romania, Bulgaria
        "TIA" to (41.328 to 19.819), "SCV" to (47.651 to 26.255), "OTP" to (44.426 to 26.102), "CLJ" to (46.771 to 23.623), "IAS" to (47.159 to 27.587),
        "TSR" to (45.749 to 21.209), "SBZ" to (45.793 to 24.152), "SOF" to (42.698 to 23.322), "VAR" to (43.214 to 27.915), "BOJ" to (42.505 to 27.463),
        "ZAG" to (45.815 to 15.982), "SPU" to (43.508 to 16.440), "DBV" to (42.650 to 18.094), "ZAD" to (44.119 to 15.231), "PUY" to (44.866 to 13.850),
        "LJU" to (46.056 to 14.506), "BEG" to (44.787 to 20.457), "SJJ" to (43.856 to 18.413), "TGD" to (42.441 to 19.263), "SKP" to (41.998 to 21.425), "OHD" to (41.117 to 20.802),
        // Italy and Malta
        "BGY" to (45.698 to 9.677), "MXP" to (45.464 to 9.190), "LIN" to (45.464 to 9.190), "FCO" to (41.903 to 12.496), "CIA" to (41.903 to 12.496),
        "NAP" to (40.852 to 14.268), "PSA" to (43.723 to 10.402), "FLR" to (43.769 to 11.256), "BLQ" to (44.494 to 11.343), "VCE" to (45.440 to 12.316),
        "TSF" to (45.440 to 12.316), "VRN" to (45.438 to 10.992), "TRN" to (45.070 to 7.687), "GOA" to (44.405 to 8.946), "BRI" to (41.117 to 16.872),
        "BDS" to (40.632 to 17.942), "CTA" to (37.507 to 15.083), "PMO" to (38.116 to 13.361), "TPS" to (38.018 to 12.514), "CAG" to (39.224 to 9.122),
        "AHO" to (40.558 to 8.319), "OLB" to (40.923 to 9.498), "PSR" to (42.464 to 14.214), "AOI" to (43.616 to 13.519), "TRS" to (45.650 to 13.777), "MLA" to (35.899 to 14.514),
        // Greece, Cyprus, Turkey
        "ATH" to (37.984 to 23.728), "SKG" to (40.640 to 22.944), "CHQ" to (35.514 to 24.018), "HER" to (35.339 to 25.144), "RHO" to (36.434 to 28.217),
        "CFU" to (39.624 to 19.922), "KGS" to (36.893 to 27.288), "ZTH" to (37.781 to 20.896), "JTR" to (36.417 to 25.432), "JMK" to (37.446 to 25.328),
        "LCA" to (34.917 to 33.630), "PFO" to (34.776 to 32.424), "AYT" to (36.897 to 30.713), "DLM" to (36.750 to 28.790), "BJV" to (37.034 to 27.430),
        "ADB" to (38.423 to 27.143), "IST" to (41.008 to 28.978), "SAW" to (41.008 to 28.978),
        // UK and Channel Islands, France (hidden by default, but can be switched on)
        "BHD" to (54.597 to -5.930), "BFS" to (54.597 to -5.930), "GLA" to (55.864 to -4.252), "EDI" to (55.953 to -3.188),
        "INV" to (57.478 to -4.224), "ABZ" to (57.150 to -2.094), "NCL" to (54.978 to -1.618), "MAN" to (53.481 to -2.243),
        "JER" to (49.186 to -2.110), "GCI" to (49.455 to -2.536), "IOM" to (54.150 to -4.482), "NQY" to (50.415 to -5.073),
        "CDG" to (48.857 to 2.352), "ORY" to (48.857 to 2.352), "BVA" to (48.857 to 2.352), "NCE" to (43.710 to 7.262),
        "BOD" to (44.838 to -0.579), "LYS" to (45.764 to 4.836), "MRS" to (43.297 to 5.370), "TLS" to (43.605 to 1.444),
        "NTE" to (47.218 to -1.554), "BIQ" to (43.483 to -1.559), "GNB" to (45.188 to 5.724), "CMF" to (45.564 to 5.918),
        "LRH" to (46.160 to -1.151), "BES" to (48.390 to -4.486), "FNI" to (43.837 to 4.360), "MPL" to (43.611 to 3.877),
        "PGF" to (42.699 to 2.895), "CCF" to (43.213 to 2.349), "BZR" to (43.344 to 3.216), "AJA" to (41.919 to 8.738), "BIA" to (42.697 to 9.450),
        // North Africa
        "RAK" to (31.629 to -7.981), "AGA" to (30.428 to -9.598), "FEZ" to (34.033 to -5.000), "TNG" to (35.759 to -5.834), "RBA" to (34.020 to -6.841),
        "ESU" to (31.513 to -9.770), "NDR" to (35.168 to -2.933), "OUD" to (34.682 to -1.908),
    )

    fun of(code: String): Pair<Double, Double>? =
        coords[code.uppercase()] ?: World.airport(code)?.let { it.lat to it.lon }

    /** Readable name for any airport code, e.g. "Kraków". */
    fun cityOf(code: String): String = World.airport(code)?.city ?: code.uppercase()
}

/** Where a deal goes on the map: its own position if the feed gives one, otherwise the table. */
fun Deal.point(): Pair<Double, Double>? = if (lat != null && lon != null) lat to lon else Places.of(to)
