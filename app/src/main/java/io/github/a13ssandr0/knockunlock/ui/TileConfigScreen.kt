// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.a13ssandr0.knockunlock.R
import io.github.a13ssandr0.knockunlock.data.Device
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.data.TileConfigStore
import io.github.a13ssandr0.knockunlock.data.defaultDoorName
import io.github.a13ssandr0.knockunlock.data.displayName

/** Assigns one or more doors to each of the 25 tiles (checklist). Opens no door. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TileConfigScreen(store: DeviceStore, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tiles = remember { TileConfigStore(ctx) }
    val devices by store.devices.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tiles_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            Text(
                stringResource(R.string.tiles_info),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn {
                items(TileConfigStore.COUNT) { i ->
                    val refs = remember(version) { tiles.get(i) }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.tile_name, i + 1)) },
                        supportingContent = { Text(summary(ctx, refs, devices)) },
                        modifier = Modifier.clickable { editing = i },
                    )
                }
            }
        }
    }

    editing?.let { i ->
        TileDialog(
            index = i, devices = devices, initial = tiles.get(i),
            onDismiss = { editing = null },
            onSave = { tiles.set(i, it); version++; editing = null },
        )
    }
}

private fun summary(ctx: Context, refs: List<DoorRef>, devices: List<Device>): String {
    if (refs.isEmpty()) return ctx.getString(R.string.tile_not_configured)
    return refs.joinToString(", ") { ref ->
        val d = devices.firstOrNull { it.id == ref.deviceId }
        val doorName = d?.doors?.firstOrNull { it.index == ref.doorIndex }?.displayName(ctx)
            ?: defaultDoorName(ctx, ref.doorIndex)
        if (d != null) ctx.getString(R.string.tile_summary, doorName, d.name)
        else ctx.getString(R.string.tile_summary_removed, doorName)
    }
}

@Composable
private fun TileDialog(
    index: Int,
    devices: List<Device>,
    initial: List<DoorRef>,
    onDismiss: () -> Unit,
    onSave: (List<DoorRef>) -> Unit,
) {
    val ctx = LocalContext.current
    // With no doors there is nothing to choose: a simple notice with OK, no list and no "Save".
    if (devices.all { d -> d.doors.none { !it.hidden } }) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.tile_no_doors_title)) },
            text = { Text(stringResource(R.string.tile_no_doors_body)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
        )
        return
    }

    val selected = remember { mutableStateListOf<DoorRef>().apply { addAll(initial) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tile_dialog_title, index + 1)) },
        text = {
            LazyColumn {
                devices.forEach { d ->
                    val visible = d.doors.filterNot { it.hidden }
                    if (visible.isEmpty()) return@forEach
                    item(key = "h-${d.id}") {
                        Text(d.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(visible, key = { "${d.id}:${it.index}" }) { door ->
                        val ref = DoorRef(d.id, door.index)
                        val checked = ref in selected
                        Row(
                            Modifier.fillMaxWidth().clickable { if (checked) selected.remove(ref) else selected.add(ref) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { if (it) selected.add(ref) else selected.remove(ref) })
                            Text(door.displayName(ctx))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected.toList()) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
