package com.westhockey.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.westhockey.app.data.Division
import com.westhockey.app.data.Prefs
import com.westhockey.app.data.Repository
import com.westhockey.app.data.Settings
import com.westhockey.app.data.TeamRef

class AppNav(
    val openDivision: (Division) -> Unit,
    val openTeam: (TeamRef) -> Unit,
    val openLeagues: () -> Unit,
    val back: () -> Unit,
)

val LocalPrefs = staticCompositionLocalOf<Prefs> { error("Prefs not provided") }
val LocalRepo = staticCompositionLocalOf<Repository> { error("Repository not provided") }
val LocalNav = staticCompositionLocalOf<AppNav> { error("Nav not provided") }

@Composable
fun settings(): Settings {
    val s by LocalPrefs.current.state.collectAsStateWithLifecycle()
    return s
}

/** Colour lookup for any team name, using the user's saved kit colours. */
fun Settings.colourFn(): (String) -> Pair<Color, Color> = { team -> teamColours(team, coloursOf(team)) }
