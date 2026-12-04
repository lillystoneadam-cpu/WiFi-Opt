package com.wifiopt.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Container tab for the standalone instruments: metal detector and field recorder. */
@Composable
fun ToolsScreen() {
    var sel by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Detector", "Recorder", "TV")
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEachIndexed { i, t ->
                FilterChip(selected = sel == i, onClick = { sel = i }, label = { Text(t) })
            }
        }
        when (sel) {
            0 -> MetalScreen()
            1 -> FieldRecorderScreen()
            else -> TvRemoteScreen()
        }
    }
}
