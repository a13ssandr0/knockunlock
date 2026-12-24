// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.a13ssandr0.knockunlock.BiometricGate
import io.github.a13ssandr0.knockunlock.DoorWidget
import io.github.a13ssandr0.knockunlock.R
import io.github.a13ssandr0.knockunlock.data.Device
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.Door
import io.github.a13ssandr0.knockunlock.data.SessionLock
import io.github.a13ssandr0.knockunlock.data.defaultDoorName
import io.github.a13ssandr0.knockunlock.net.DahuaClient
import io.github.a13ssandr0.knockunlock.net.DahuaException
import io.github.a13ssandr0.knockunlock.net.Phase
import kotlinx.coroutines.launch
import java.util.UUID

/** Notice shown after saving: [credentials] says whether the controller rejected username/password. */
private data class Notice(val reason: String, val credentials: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceEditScreen(store: DeviceStore, deviceId: String?, onDone: () -> Unit) {
    // Credentials can be read only right after the fingerprint asked by the list (15 s window).
    val loaded = remember(deviceId) { deviceId?.let { store.getWithSecrets(it) } }
    val secretsError = loaded?.exceptionOrNull()?.message
    val existing = remember(deviceId) { loaded?.getOrNull() ?: deviceId?.let { store.get(it) } }
    val newId = remember { UUID.randomUUID().toString() }
    val ctx = LocalContext.current
    val activity = ctx.findFragmentActivity()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var host by remember { mutableStateOf(existing?.host ?: "") }
    var port by remember { mutableStateOf((existing?.port ?: 37777).toString()) }
    var user by remember { mutableStateOf(existing?.user ?: "admin") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var doors by remember { mutableStateOf(existing?.doors ?: emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    // Notice shown AFTER saving if the controller did not answer (the save has already happened).
    var notice by remember { mutableStateOf<Notice?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun message(text: String) = scope.launch { snack.showSnackbar(text) }

    fun currentDevice(): Device? {
        val p = port.toIntOrNull()
        if (name.isBlank() || host.isBlank() || user.isBlank() || password.isEmpty() || p == null || p !in 1..65535) {
            message(ctx.getString(R.string.fill_all_fields))
            return null
        }
        return Device(
            id = existing?.id ?: newId, name = name.trim(), host = host.trim(), port = p,
            user = user.trim(), password = password, doors = doors,
        )
    }

    // Keeps labels and "hidden" of already known doors when the list is read again.
    fun merge(found: List<Door>): List<Door> = found.map { f ->
        doors.firstOrNull { it.index == f.index }?.let { f.copy(label = it.label, hidden = it.hidden) } ?: f
    }

    // Writes the device; [onSaved] runs only if the write succeeded.
    fun persist(d: Device, onSaved: () -> Unit) {
        fun write(): Boolean = try { store.upsert(d); true } catch (e: Exception) { false }
        fun saved() {
            SessionLock.put(d) // if the session is active, the RAM cache stays aligned
            DoorWidget.refresh(ctx)
            onSaved()
        }
        if (write()) { saved(); return }
        // Authentication expired (15 s window): ask for the fingerprint again and retry.
        BiometricGate.ask(
            activity, activity.getString(R.string.auth_subtitle_save),
            onOk = { if (write()) saved() else message(ctx.getString(R.string.cannot_save_credentials)) },
            onFail = { message(it) }
        )
    }

    // Even just reading the doors USES the credentials on the controller: unlocked session or
    // fingerprint (unlike save/delete, which always verify again).
    fun refreshDoors() {
        val d = currentDevice() ?: return
        BiometricGate.unlockThen(
            activity, activity.getString(R.string.auth_subtitle_use),
            onOk = {
                busy = true
                scope.launch {
                    val r = DahuaClient.discoverDoors(d)
                    busy = false
                    r.onSuccess {
                        doors = merge(it)
                        message(ctx.resources.getQuantityString(R.plurals.doors_found, it.size, it.size))
                    }.onFailure { message(it.message ?: ctx.getString(R.string.error_generic)) }
                }
            },
            onFail = { message(it) }
        )
    }

    // ALWAYS save first. The controller is contacted afterwards, and only if needed (new device, doors
    // still unknown or connection data changed): if it does not answer, a notice with OK.
    fun save() {
        val d = currentDevice() ?: return
        val needsCheck = existing == null || d.doors.isEmpty() ||
            existing.host != d.host || existing.port != d.port ||
            existing.user != d.user || existing.password != d.password
        BiometricGate.ask(
            activity, activity.getString(R.string.auth_subtitle_save),
            onOk = {
                persist(d) {
                    if (!needsCheck) {
                        onDone()
                    } else {
                        busy = true
                        scope.launch {
                            val r = DahuaClient.discoverDoors(d)
                            busy = false
                            r.onSuccess { found ->
                                val updated = d.copy(doors = merge(found))
                                store.updateDoors(d.id, updated.doors) // non-secret data only
                                SessionLock.put(updated)
                                DoorWidget.refresh(ctx)
                                onDone()
                            }.onFailure {
                                // The error type (not the text, which changes with the language) decides the hint.
                                notice = Notice(
                                    reason = it.message ?: ctx.getString(R.string.error_generic),
                                    credentials = (it as? DahuaException)?.kind == Phase.Kind.CREDENTIALS,
                                )
                            }
                        }
                    }
                }
            },
            onFail = { message(it) }
        )
    }

    fun delete() {
        BiometricGate.ask(
            activity, activity.getString(R.string.auth_subtitle_delete),
            onOk = {
                store.delete(existing!!.id)
                SessionLock.remove(existing.id)
                DoorWidget.refresh(ctx)
                onDone()
            },
            onFail = { message(it) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (existing == null) R.string.title_new_device else R.string.title_edit_device))
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (secretsError != null) {
                Text(
                    stringResource(R.string.secrets_error, secretsError),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedTextField(
                name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    host, { host = it }, label = { Text(stringResource(R.string.field_host)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    port, { port = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.field_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.5f),
                )
            }
            OutlinedTextField(
                user, { user = it }, label = { Text(stringResource(R.string.field_user)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                password, { password = it }, label = { Text(stringResource(R.string.field_password)) }, singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    TextButton(onClick = { showPassword = !showPassword }) {
                        Text(stringResource(if (showPassword) R.string.action_hide else R.string.action_show))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.doors_title),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { refreshDoors() }, enabled = !busy) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Text(stringResource(R.string.refresh_doors), Modifier.padding(start = 8.dp))
                }
            }
            if (doors.isEmpty()) {
                Text(
                    stringResource(R.string.doors_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            doors.forEach { door ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        door.label ?: "",
                        { v -> doors = doors.map { if (it.index == door.index) it.copy(label = v.ifBlank { null }) else it } },
                        label = { Text(stringResource(R.string.door_label_field, defaultDoorName(ctx, door.index))) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.door_hidden), style = MaterialTheme.typography.labelSmall)
                        Switch(
                            checked = door.hidden,
                            onCheckedChange = { v -> doors = doors.map { if (it.index == door.index) it.copy(hidden = v) else it } },
                        )
                    }
                }
            }

            Button(onClick = { save() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (busy) R.string.save_busy else R.string.action_save))
            }
            if (existing != null) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.delete_device), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    notice?.let { n ->
        // "Edit" stays on the form (data already saved) to fix it now; "OK" leaves.
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text(stringResource(R.string.saved_title)) },
            text = {
                val reason = if (n.credentials) stringResource(R.string.saved_reason_hint, n.reason) else n.reason
                Text(stringResource(R.string.saved_body, reason))
            },
            confirmButton = {
                TextButton(onClick = { notice = null; onDone() }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { notice = null }) { Text(stringResource(R.string.action_edit)) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; delete() }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
