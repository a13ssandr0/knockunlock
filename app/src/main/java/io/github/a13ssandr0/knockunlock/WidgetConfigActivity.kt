// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.data.displayName
import io.github.a13ssandr0.knockunlock.ui.AppTheme
import kotlinx.coroutines.launch

/** Shown when a widget is created: the user picks the door that widget will open. */
class WidgetConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Exported for the launcher: ignore ids that are not one of our widgets (any app can start this).
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider
        if (provider != ComponentName(this, DoorWidgetReceiver::class.java)) {
            finish()
            return
        }
        val store = DeviceStore.get(this)
        setContent {
            AppTheme {
                val devices by store.devices.collectAsState()
                val choices = devices.flatMap { d -> d.doors.filterNot { it.hidden }.map { d to it } }
                Scaffold { padding ->
                    Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                        Text(getString(R.string.widget_config_title), style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                        if (choices.isEmpty()) {
                            Text(
                                getString(R.string.widget_no_doors),
                                modifier = Modifier.padding(vertical = 16.dp)
                            )
                            Button(onClick = {
                                startActivity(Intent(this@WidgetConfigActivity, MainActivity::class.java))
                                finish()
                            }) { Text(getString(R.string.widget_open_app)) }
                        } else {
                            LazyColumn {
                                items(choices.size) { i ->
                                    val (device, door) = choices[i]
                                    ListItem(
                                        headlineContent = { Text(door.displayName(this@WidgetConfigActivity)) },
                                        supportingContent = { Text(device.name) },
                                        modifier = Modifier.clickable { choose(DoorRef(device.id, door.index)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun choose(ref: DoorRef) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(widgetId)
            DoorWidget.bind(this@WidgetConfigActivity, glanceId, ref)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }
    }
}
