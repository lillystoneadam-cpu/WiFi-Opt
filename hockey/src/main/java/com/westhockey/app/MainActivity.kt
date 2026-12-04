package com.westhockey.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.westhockey.app.data.Division
import com.westhockey.app.data.Names
import com.westhockey.app.data.Prefs
import com.westhockey.app.data.Repository
import com.westhockey.app.data.TeamRef
import com.westhockey.app.notify.ResultsWorker
import com.westhockey.app.ui.AppNav
import com.westhockey.app.ui.DivisionScreen
import com.westhockey.app.ui.HomeScreen
import com.westhockey.app.ui.LeaguesScreen
import com.westhockey.app.ui.LocalNav
import com.westhockey.app.ui.LocalPrefs
import com.westhockey.app.ui.LocalRepo
import com.westhockey.app.ui.SettingsScreen
import com.westhockey.app.ui.TeamScreen
import com.westhockey.app.ui.WestHockeyTheme
import com.westhockey.app.ui.settings

class WestHockeyApp : Application() {
    val prefs by lazy { Prefs(this) }

    override fun onCreate() {
        super.onCreate()
        ResultsWorker.createChannels(this)
        ResultsWorker.schedule(this)
    }
}

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

private val tabItems = listOf(
    TabItem("home", "My team", Icons.Filled.Home),
    TabItem("leagues", "Leagues", Icons.Filled.EmojiEvents),
    TabItem("settings", "Settings", Icons.Filled.Settings),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as WestHockeyApp
        setContent {
            WestHockeyTheme {
                CompositionLocalProvider(
                    LocalPrefs provides app.prefs,
                    LocalRepo provides Repository.get(this),
                ) { AppRoot() }
            }
        }
    }
}

private fun strArgs(vararg names: String) = names.map { n ->
    navArgument(n) { type = NavType.StringType; defaultValue = "" }
}

private fun enc(s: String?) = Uri.encode(s ?: "")

@Composable
private fun AppRoot() {
    val navController = rememberNavController()
    val ctx = LocalContext.current
    val s = settings()
    val nav = remember(navController) { appNav(navController) }

    // Keep the background result check in step with the settings.
    LaunchedEffect(s.notificationsOn, s.checkEveryHours, s.notifyTeams.map { it.key }) { ResultsWorker.schedule(ctx) }

    // Ask for notification permission once the user has a team to be notified about.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(s.notifyTeams.isNotEmpty(), s.notificationsOn) {
        if (Build.VERSION.SDK_INT >= 33 && s.notificationsOn && s.notifyTeams.isNotEmpty() &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    CompositionLocalProvider(LocalNav provides nav) {
        Scaffold(bottomBar = {
            NavigationBar {
                tabItems.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route,
                        onClick = { navController.goToTab(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label) },
                    )
                }
            }
        }) { pad ->
            NavHost(navController, startDestination = "home", modifier = Modifier.padding(bottom = pad.calculateBottomPadding()).consumeWindowInsets(pad)) {
                composable("home") { HomeScreen() }
                composable("leagues") { LeaguesScreen() }
                composable("settings") { SettingsScreen() }
                composable("division?url={url}&name={name}", arguments = strArgs("url", "name")) { e ->
                    val url = e.arguments?.getString("url").orEmpty()
                    val name = e.arguments?.getString("name").orEmpty()
                    DivisionScreen(Division(name, url, Names.genderOf("$name $url"), Names.tierOf(name)))
                }
                composable("team?name={name}&url={url}&div={div}&divName={divName}", arguments = strArgs("name", "url", "div", "divName")) { e ->
                    val a = e.arguments
                    TeamScreen(
                        TeamRef(
                            name = a?.getString("name").orEmpty(),
                            url = a?.getString("url")?.ifEmpty { null },
                            divisionUrl = a?.getString("div").orEmpty(),
                            divisionName = a?.getString("divName").orEmpty(),
                        ),
                    )
                }
            }
        }
    }
}

private fun NavHostController.goToTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private fun appNav(nav: NavHostController) = AppNav(
    openDivision = { d -> nav.navigate("division?url=${enc(d.url)}&name=${enc(d.name)}") },
    openTeam = { t -> nav.navigate("team?name=${enc(t.name)}&url=${enc(t.url)}&div=${enc(t.divisionUrl)}&divName=${enc(t.divisionName)}") },
    openLeagues = { nav.goToTab("leagues") },
    back = { nav.popBackStack() },
)
