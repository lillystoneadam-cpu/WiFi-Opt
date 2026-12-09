package com.lillystone.under30.data

/**
 * The From and To choices. From: "ALL" (any airport), "UK" (any UK airport), "LON" (any London airport) or an airport code.
 * To: "ALL" (anywhere), "R:<region>" (e.g. R:Europe) or "C:<country code>" (e.g. C:ES).
 */
object Match {
    val UK_CC = setOf("GB", "JE", "GG", "IM")
    val LONDON = setOf("LHR", "LGW", "STN", "LTN", "SEN", "LCY")
    private val UK_FALLBACK = LONDON + setOf("BRS", "BHX", "MAN")

    fun isUk(code: String): Boolean = World.airport(code)?.let { it.cc in UK_CC } ?: (code.uppercase() in UK_FALLBACK)

    fun from(code: String, f: String): Boolean = when (f) {
        "ALL" -> true
        "UK" -> isUk(code)
        "LON" -> code.uppercase() in LONDON
        else -> code.equals(f, ignoreCase = true)
    }

    fun to(d: Deal, t: String): Boolean = when {
        t == "ALL" || t.isBlank() -> true
        t.startsWith("R:") -> World.region(d.cc) == t.substring(2)
        t.startsWith("C:") -> d.cc == t.substring(2)
        else -> true
    }

    fun fromLabel(f: String): String = when (f) {
        "ALL" -> "Any airport"
        "UK" -> "Any UK airport"
        "LON" -> "London (all)"
        else -> World.airport(f)?.city ?: f
    }

    fun toLabel(t: String): String = when {
        t == "ALL" || t.isBlank() -> "Anywhere"
        t.startsWith("R:") -> t.substring(2)
        t.startsWith("C:") -> World.countryName(t.substring(2)) ?: t.substring(2)
        else -> t
    }
}
