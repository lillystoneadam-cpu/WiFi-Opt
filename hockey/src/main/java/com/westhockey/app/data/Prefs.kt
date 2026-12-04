package com.westhockey.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A team as the app remembers it: its name, its page and its division. */
data class TeamRef(
    val name: String,
    val url: String?,
    val divisionUrl: String,
    val divisionName: String,
) {
    val key get() = Names.key(name) + "@" + divisionUrl

    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("url", url ?: "").put("div", divisionUrl).put("divName", divisionName)

    companion object {
        fun fromJson(o: JSONObject) = TeamRef(
            o.getString("name"), o.optString("url").ifEmpty { null }, o.getString("div"), o.optString("divName"),
        )
    }
}

/** Two kit colours chosen by the user (ARGB ints). */
data class KitColours(val primary: Int, val secondary: Int)

data class Settings(
    val myTeam: TeamRef? = null,
    val followed: List<TeamRef> = emptyList(),
    val favouriteDivisions: Set<String> = emptySet(),
    val notificationsOn: Boolean = true,
    val checkEveryHours: Int = 3,
    val matchdayReminders: Boolean = true,
    val formGames: Int = 5,
    val customDivisions: List<String> = emptyList(),
    val colours: Map<String, KitColours> = emptyMap(),
) {
    /** My team plus followed teams, without duplicates: the teams that get notifications. */
    val notifyTeams: List<TeamRef> get() = (listOfNotNull(myTeam) + followed).distinctBy { it.key }

    fun isFollowed(t: TeamRef) = followed.any { it.key == t.key }
    fun isMyTeam(name: String, divisionUrl: String) =
        myTeam != null && myTeam.divisionUrl == divisionUrl && Names.same(myTeam.name, name)
    fun isFollowedName(name: String) = notifyTeams.any { Names.same(it.name, name) }
    fun coloursOf(team: String) = colours[Names.key(team)]
}

/** Settings stored in SharedPreferences, exposed as a flow so screens update at once. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("west_hockey", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Settings> = _state.asStateFlow()
    val current get() = _state.value

    private fun read(): Settings {
        val followed = runCatching {
            val arr = JSONArray(sp.getString("followed", "[]"))
            (0 until arr.length()).map { TeamRef.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        val my = sp.getString("myTeam", null)?.let { runCatching { TeamRef.fromJson(JSONObject(it)) }.getOrNull() }
        val colours = runCatching {
            val o = JSONObject(sp.getString("colours", "{}")!!)
            o.keys().asSequence().associateWith { k ->
                val a = o.getJSONArray(k); KitColours(a.getInt(0), a.getInt(1))
            }
        }.getOrDefault(emptyMap())
        return Settings(
            myTeam = my,
            followed = followed,
            favouriteDivisions = sp.getStringSet("favDivs", emptySet())!!.toSet(),
            notificationsOn = sp.getBoolean("notify", true),
            checkEveryHours = sp.getInt("everyHours", 3),
            matchdayReminders = sp.getBoolean("matchday", true),
            formGames = sp.getInt("formGames", 5),
            customDivisions = sp.getString("customDivs", "")!!.split('\n').filter { it.isNotBlank() },
            colours = colours,
        )
    }

    private fun save(s: Settings) {
        val followed = JSONArray().apply { s.followed.forEach { put(it.toJson()) } }
        val colours = JSONObject().apply { s.colours.forEach { (k, v) -> put(k, JSONArray().put(v.primary).put(v.secondary)) } }
        sp.edit()
            .putString("myTeam", s.myTeam?.toJson()?.toString())
            .putString("followed", followed.toString())
            .putStringSet("favDivs", s.favouriteDivisions)
            .putBoolean("notify", s.notificationsOn)
            .putInt("everyHours", s.checkEveryHours)
            .putBoolean("matchday", s.matchdayReminders)
            .putInt("formGames", s.formGames)
            .putString("customDivs", s.customDivisions.joinToString("\n"))
            .putString("colours", colours.toString())
            .apply()
        _state.value = s
    }

    fun update(change: (Settings) -> Settings) = save(change(current))

    fun setMyTeam(t: TeamRef?) = update { it.copy(myTeam = t) }
    fun toggleFollow(t: TeamRef) = update { s ->
        if (s.isFollowed(t)) s.copy(followed = s.followed.filterNot { it.key == t.key }) else s.copy(followed = s.followed + t)
    }
    fun toggleFavouriteDivision(url: String) = update { s ->
        s.copy(favouriteDivisions = if (url in s.favouriteDivisions) s.favouriteDivisions - url else s.favouriteDivisions + url)
    }
    fun setColours(team: String, c: KitColours?) = update { s ->
        s.copy(colours = if (c == null) s.colours - Names.key(team) else s.colours + (Names.key(team) to c))
    }

    // Book-keeping for notifications, kept apart from the settings above.
    fun notifiedIds(): Set<String> = sp.getStringSet("notified", emptySet())!!.toSet()
    fun setNotifiedIds(ids: Set<String>) = sp.edit().putStringSet("notified", ids.toList().takeLast(2000).toSet()).apply()
    fun seededDivisions(): Set<String> = sp.getStringSet("seeded", emptySet())!!.toSet()
    fun setSeededDivisions(s: Set<String>) = sp.edit().putStringSet("seeded", s).apply()
    var lastCheck: Long
        get() = sp.getLong("lastCheck", 0)
        set(v) = sp.edit().putLong("lastCheck", v).apply()
}
