package com.lillystone.under30.data

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("under30", Context.MODE_PRIVATE)

    var alertsOn: Boolean
        get() = sp.getBoolean("alertsOn", true)
        set(v) = sp.edit().putBoolean("alertsOn", v).apply()

    /** Only alert for fares at or below this price. */
    var alertMax: Int
        get() = sp.getInt("alertMax", 30)
        set(v) = sp.edit().putInt("alertMax", v).apply()

    /** Departure groups (BRS, BHX, LON) to alert for. */
    var airports: Set<String>
        get() = sp.getStringSet("airports", null)?.toSet() ?: setOf("UK")
        set(v) = sp.edit().putStringSet("airports", v).apply()

    var seenIds: Set<String>
        get() = sp.getStringSet("seen", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("seen", v).apply()

    var seeded: Boolean
        get() = sp.getBoolean("seeded", false)
        set(v) = sp.edit().putBoolean("seeded", v).apply()

    var lastCheck: Long
        get() = sp.getLong("lastCheck", 0L)
        set(v) = sp.edit().putLong("lastCheck", v).apply()

    /** One-way price band shown across the app, £30 to £100. */
    var tier: Int
        get() = sp.getInt("tier", 30)
        set(v) = sp.edit().putInt("tier", v).apply()

    /** "oneway" or "return", and the return trip's own price band and length of stay. */
    var trip: String
        get() = sp.getString("trip", "oneway") ?: "oneway"
        set(v) = sp.edit().putString("trip", v).apply()
    var tierReturn: Int
        get() = sp.getInt("tierReturn", 100)
        set(v) = sp.edit().putInt("tierReturn", v).apply()
    var nights: String
        get() = sp.getString("nights", "") ?: ""
        set(v) = sp.edit().putString("nights", v).apply()

    /** Dates picked on the Deals tab, as saved by [DatePick]. */
    var dates: String
        get() = sp.getString("dates", "") ?: ""
        set(v) = sp.edit().putString("dates", v).apply()

    /** Country codes (ISO-2) the user has hidden. UK and France are hidden to start with. */
    var excluded: Set<String>
        get() = sp.getStringSet("excluded", null)?.toSet() ?: FeedParser.DEFAULT_EXCLUDED
        set(v) = sp.edit().putStringSet("excluded", v).apply()

    /** Search tab: "from" airport code, "to" (blank = everywhere, "cc:XX" = a country, or an airport code), month "yyyy-MM" or blank. */
    var searchFrom: String
        get() = sp.getString("searchFrom", "BRS") ?: "BRS"
        set(v) = sp.edit().putString("searchFrom", v).apply()
    var searchTo: String
        get() = sp.getString("searchTo", "") ?: ""
        set(v) = sp.edit().putString("searchTo", v).apply()
    var searchMonth: String
        get() = sp.getString("searchMonth", "") ?: ""
        set(v) = sp.edit().putString("searchMonth", v).apply()
    /** Recent searches, newest first, as "from|to|month" lines. */
    var recent: List<String>
        get() = (sp.getString("recent", "") ?: "").split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("recent", v.take(8).joinToString("\n")).apply()

    var filterFrom: String
        get() = sp.getString("filterFrom", "UK") ?: "UK"
        set(v) = sp.edit().putString("filterFrom", v).apply()

    /** Destination choice: "ALL", "R:Europe" or "C:ES". */
    var filterTo: String
        get() = sp.getString("filterTo", "ALL") ?: "ALL"
        set(v) = sp.edit().putString("filterTo", v).apply()

    var sort: String
        get() = sp.getString("sort", "price") ?: "price"
        set(v) = sp.edit().putString("sort", v).apply()
}
