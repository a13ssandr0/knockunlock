// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.a13ssandr0.knockunlock.BiometricGate
import io.github.a13ssandr0.knockunlock.R
import io.github.a13ssandr0.knockunlock.SettingsActivity
import io.github.a13ssandr0.knockunlock.WidgetStatus
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.data.SessionLock
import io.github.a13ssandr0.knockunlock.data.displayName
import io.github.a13ssandr0.knockunlock.net.DahuaClient
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    store: DeviceStore,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
) {
    val devices by store.devices.collectAsState()
    val unlocked by SessionLock.unlocked.collectAsState()
    val ctx = LocalContext.current
    val activity = ctx.findFragmentActivity()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var busy by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // The FAB collapses to just the icon when scrolling down and expands at the top or when scrolling up.
    val fabExpanded by remember {
        derivedStateOf { !listState.canScrollBackward || listState.lastScrolledBackward }
    }

    // Really opens the door: only from a tap on "Open", after biometrics.
    fun open(ref: DoorRef) {
        if (busy) return
        BiometricGate.unlockThen(
            activity, activity.getString(R.string.auth_subtitle_open),
            onOk = {
                busy = true
                scope.launch {
                    val r = DahuaClient.openDoors(listOf(ref), WidgetStatus.callback(activity))
                    busy = false
                    snack.showSnackbar(r.getOrElse { it.message ?: ctx.getString(R.string.error_generic) })
                }
            },
            onFail = { scope.launch { snack.showSnackbar(it) } }
        )
    }

    // Editing = being able to read the credentials: the fingerprint is needed just to get in.
    fun edit(id: String) {
        BiometricGate.ask(
            activity, activity.getString(R.string.auth_subtitle_edit),
            onOk = { onEdit(id) },
            onFail = { scope.launch { snack.showSnackbar(it) } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    // Padlock: open and blue = session unlocked (tap to lock now), closed and grey = locked.
                    TextButton(
                        // Fixed blue: the theme primary follows the wallpaper.
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (unlocked) Color(0xFF1E88E5) else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        onClick = {
                            if (unlocked) {
                                SessionLock.lock()
                                scope.launch { snack.showSnackbar(ctx.getString(R.string.snack_locked)) }
                            } else {
                                BiometricGate.unlockThen(
                                    activity, activity.getString(R.string.auth_subtitle_unlock),
                                    onOk = {
                                        val minutes = (SessionLock.TIMEOUT_MS / 60_000L).toInt()
                                        scope.launch {
                                            snack.showSnackbar(
                                                ctx.resources.getQuantityString(R.plurals.snack_unlocked, minutes, minutes)
                                            )
                                        }
                                    },
                                    onFail = { scope.launch { snack.showSnackbar(it) } }
                                )
                            }
                    }) {
                        Icon(
                            if (unlocked) painterResource(R.drawable.ic_lock_open)
                            else rememberVectorPainter(Icons.Default.Lock),
                            contentDescription = stringResource(if (unlocked) R.string.cd_lock_now else R.string.cd_unlock),
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(if (unlocked) R.string.state_unlocked else R.string.state_locked))
                    }
                    IconButton(onClick = { ctx.startActivity(Intent(ctx, SettingsActivity::class.java)) }) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                expanded = fabExpanded,
                // The text is not exposed to accessibility by the extended FAB, so the icon carries the label.
                icon = { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.fab_add_device)) },
                text = { Text(stringResource(R.string.fab_add_device)) },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        if (devices.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.empty_devices),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.padding(pad),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(devices, key = { it.id }) { d ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${d.host}:${d.port}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { edit(d.id) }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                                }
                            }
                            val doors = d.doors.filterNot { it.hidden }
                            if (doors.isEmpty()) {
                                Text(
                                    stringResource(R.string.device_no_doors_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                            doors.forEach { door ->
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(door.displayName(ctx), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    FilledTonalButton(
                                        onClick = { open(DoorRef(d.id, door.index)) },
                                        enabled = !busy,
                                    ) { Text(stringResource(R.string.action_open)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
