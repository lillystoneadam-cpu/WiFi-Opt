package com.westhockey.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.westhockey.app.data.Names
import com.westhockey.app.data.Repository
import com.westhockey.app.data.TeamIndex
import com.westhockey.app.notify.ResultsWorker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val prefs = LocalPrefs.current
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val s = settings()
    val ctx = LocalContext.current
    var addDialog by remember { mutableStateOf(false) }
    var permissionTick by remember { mutableStateOf(0) }
    val granted = remember(permissionTick) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionTitle("Result notifications")
            ListItem(
                headlineContent = { Text("Notify me of results") },
                supportingContent = { Text("For your team and teams you follow (bell icon on a team page)") },
                trailingContent = {
                    Switch(checked = s.notificationsOn, onCheckedChange = { on ->
                        prefs.update { it.copy(notificationsOn = on) }
                        if (on && !granted && Build.VERSION.SDK_INT >= 33) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    })
                },
            )
            if (s.notificationsOn && !granted) {
                StaleNote("Notifications are blocked for this app. Allow them so results can reach you.")
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }) { Text("Allow") }
                    OutlinedButton(onClick = {
                        runCatching {
                            ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("Phone settings") }
                }
            }
            ListItem(
                headlineContent = { Text("Match-day reminder") },
                supportingContent = { Text("A reminder on the morning of each game") },
                trailingContent = { Switch(checked = s.matchdayReminders, onCheckedChange = { on -> prefs.update { it.copy(matchdayReminders = on) } }) },
            )
            Text("Check for new results every", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3, 6, 12).forEach { h ->
                    FilterChip(selected = s.checkEveryHours == h, onClick = { prefs.update { it.copy(checkEveryHours = h) } },
                        label = { Text(if (h == 1) "1 hour" else "$h hours") })
                }
            }
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    ResultsWorker.checkNow(ctx)
                    Toast.makeText(ctx, "Checking for results…", Toast.LENGTH_SHORT).show()
                }) { Text("Check now") }
            }
            val last = prefs.lastCheck
            if (last > 0) Text("Last checked ${Fmt.ago(last)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))

            SectionTitle("My team")
            val my = s.myTeam
            if (my == null) {
                ListItem(headlineContent = { Text("Not set") }, supportingContent = { Text("Find it under Leagues") })
            } else {
                ListItem(
                    headlineContent = { Text(my.name) },
                    supportingContent = { Text(Names.shortDivisionName(my.divisionName)) },
                    leadingContent = { TeamBadge(my.name, teamColours(my.name, s.coloursOf(my.name)), 36.dp) },
                    trailingContent = { IconButton(onClick = { prefs.setMyTeam(null) }) { Icon(Icons.Filled.Delete, "Clear my team") } },
                    modifier = Modifier.padding(0.dp),
                )
            }

            SectionTitle("Teams you follow")
            if (s.followed.isEmpty()) ListItem(headlineContent = { Text("None yet") },
                supportingContent = { Text("Tap the bell on any team page to follow it") })
            s.followed.forEach { t ->
                ListItem(
                    headlineContent = { Text(t.name) },
                    supportingContent = { Text(Names.shortDivisionName(t.divisionName)) },
                    leadingContent = { TeamBadge(t.name, teamColours(t.name, s.coloursOf(t.name)), 36.dp) },
                    trailingContent = { IconButton(onClick = { prefs.toggleFollow(t) }) { Icon(Icons.Filled.Delete, "Unfollow") } },
                    modifier = Modifier.padding(0.dp),
                )
            }

            SectionTitle("Divisions you added")
            s.customDivisions.forEach { url ->
                ListItem(
                    headlineContent = { Text(Repository.divisionFromLink(url).name) },
                    trailingContent = {
                        IconButton(onClick = { prefs.update { it.copy(customDivisions = it.customDivisions - url) } }) {
                            Icon(Icons.Filled.Delete, "Remove")
                        }
                    },
                )
            }
            TextButton(onClick = { addDialog = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(Icons.Filled.Add, null); Text(" Add a division by link")
            }

            SectionTitle("Data")
            TextButton(onClick = {
                repo.clearCache()
                Toast.makeText(ctx, "Saved pages cleared", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Clear saved pages") }
            TextButton(onClick = {
                val urls = (Repository.LEAGUE_PAGES + repo.triedUrls()).distinct().take(8)
                Actions.share(ctx, repo.diagnose(urls))
            }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Send a problem report") }
            TextButton(onClick = { Actions.openUrl(ctx, Repository.WEST_LEAGUE_PAGE) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Open the West Hockey League website")
            }
            TextButton(onClick = nav.openLeagues, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Browse leagues") }
            Text(
                "Unofficial app. Tables, fixtures, results and player stats are read from the public England Hockey " +
                    "website pages for the West Hockey League, and saved on your phone so they open offline. " +
                    "Form tables, home/away records and head-to-heads are worked out from those results. " +
                    "If something looks wrong, check the website (open-in-browser icon on each page).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            if (TeamIndex.state.value.entries.isNotEmpty()) Text(
                "${TeamIndex.state.value.entries.size} teams indexed for search.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
    if (addDialog) AddDivisionDialog(onDismiss = { addDialog = false }) { link ->
        prefs.update { it.copy(customDivisions = (it.customDivisions + link).distinct()) }
        addDialog = false
    }
}
