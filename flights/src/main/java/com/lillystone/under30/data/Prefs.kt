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
        get() = sp.getStringSet("airports", null)?.toSet() ?: AIRPORTS.map { it.code }.toSet()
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

    var filterFrom: String
        get() = sp.getString("filterFrom", "ALL") ?: "ALL"
        set(v) = sp.edit().putString("filterFrom", v).apply()

    var sort: String
        get() = sp.getString("sort", "price") ?: "price"
        set(v) = sp.edit().putString("sort", v).apply()
}
