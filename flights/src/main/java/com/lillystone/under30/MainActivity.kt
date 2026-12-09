package com.lillystone.under30

import android.Manifest
import android.app.Application
import android.content.Intent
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.lillystone.under30.data.Prefs
import com.lillystone.under30.data.Repo
import com.lillystone.under30.notify.DealWorker
import com.lillystone.under30.ui.AlertsScreen
import com.lillystone.under30.ui.CalendarScreen
import com.lillystone.under30.ui.MapScreen
import com.lillystone.under30.ui.DealScreen
import com.lillystone.under30.ui.DealsScreen
import com.lillystone.under30.ui.SearchScreen
import com.lillystone.under30.ui.Under30Theme
import okhttp3.OkHttpClient

class Under30App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        com.lillystone.under30.data.World.init(this)
        DealWorker.createChannel(this)
        DealWorker.schedule(this)
    }

    // Wikimedia asks apps to identify themselves when loading photos.
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", Repo.USER_AGENT).build())
                }
                .build()
        }
        .crossfade(true)
        .build()
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("deals", "Deals", Icons.Filled.FlightTakeoff),
    Tab("calendar", "Calendar", Icons.Filled.CalendarMonth),
    Tab("map", "Map", Icons.Filled.Map),
    Tab("explore", "Search", Icons.Filled.Search),
    Tab("alerts", "Alerts", Icons.Filled.NotificationsActive),
)

class MainActivity : ComponentActivity() {
    private val openDeal = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openDeal.value = intent?.getStringExtra(EXTRA_DEAL)
        setContent {
            Under30Theme {
                val pending by openDeal
                AppRoot(pending) { openDeal.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openDeal.value = intent.getStringExtra(EXTRA_DEAL)
    }

    companion object {
        const val EXTRA_DEAL = "deal"
    }
}

@Composable
private fun AppRoot(pendingDeal: String?, consumed: () -> Unit) {
    val nav = rememberNavController()
    val ctx = LocalContext.current
    val repo = Repo.get(ctx)

    // Fetch fresh deals every time the app is opened or brought back to the front.
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) repo.autoRefresh(0)
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(pendingDeal) {
        if (pendingDeal != null) {
            nav.navigate("deal/${Uri.encode(pendingDeal)}")
            consumed()
        }
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && Prefs(ctx).alertsOn &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = route == null || tabs.any { it.route == route }

    Scaffold(bottomBar = {
        if (showBar) {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route,
                        onClick = { nav.goToTab(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
        }
    }) { pad ->
        NavHost(
            nav, startDestination = "deals",
            modifier = Modifier.padding(bottom = pad.calculateBottomPadding()).consumeWindowInsets(pad),
        ) {
            composable("deals") { DealsScreen(open = { nav.navigate("deal/${Uri.encode(it)}") }) }
            composable("calendar") { CalendarScreen(open = { nav.navigate("deal/${Uri.encode(it)}") }) }
            composable("map") { MapScreen(open = { nav.navigate("deal/${Uri.encode(it)}") }) }
            composable("explore") { SearchScreen() }
            composable("alerts") { AlertsScreen() }
            composable("deal/{id}") { e ->
                DealScreen(id = e.arguments?.getString("id").orEmpty(), back = { nav.popBackStack() })
            }
        }
    }
}

private fun NavHostController.goToTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
