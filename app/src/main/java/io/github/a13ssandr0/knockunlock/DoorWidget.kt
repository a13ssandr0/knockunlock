// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalGlanceId
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.data.defaultDoorName
import io.github.a13ssandr0.knockunlock.data.displayName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Material 3 widget (Glance): one instance = one door, chosen on creation. Works from a single column
 * (compact layout) and shows the phases of an opening in real time: connecting and signing in (with a
 * spinner), unlocked (padlock opening, 5 s) and errors (matching icon, 5 s), then back to normal.
 */
class DoorWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { GlanceTheme { Content(context) } }
    }

    private class Ui(
        val bg: ColorProvider,
        val fg: ColorProvider,
        /** Icon; null if the spinner goes there. */
        val icon: Int?,
        val label: String,
        val sub: String,
        val compactText: String,
        /** Padlock opening frame by frame (ViewFlipper) instead of a fixed icon. */
        val flipper: Boolean = false,
        /** The drawing already has the slot size (30x28), do not shrink it. */
        val slotIcon: Boolean = false,
    )

    @Composable
    private fun Content(context: Context) {
        val prefs = currentState<Preferences>()
        val ref = prefs[REF_KEY]?.let { DoorRef.decode(it) }
        val device = ref?.let { DeviceStore.get(context).get(it.deviceId) }
        val door = device?.doors?.firstOrNull { it.index == ref?.doorIndex }
        // Widget to (re)configure: never bound, or its controller no longer exists.
        val needsSetup = ref == null || device == null
        val doorName = if (needsSetup) context.getString(R.string.widget_setup)
        else door?.displayName(context) ?: defaultDoorName(context, ref?.doorIndex ?: 0)
        val deviceName = device?.name ?: context.getString(R.string.widget_tap_to_choose)

        // Expired transient states (unlocked, errors) count as normal, even if nothing has redrawn the
        // widget yet (e.g. the process was killed meanwhile).
        val until = prefs[UNTIL_KEY] ?: 0L
        val phase = if (until > 0 && System.currentTimeMillis() > until) PHASE_IDLE else prefs[PHASE_KEY] ?: PHASE_IDLE
        val detail = prefs[DETAIL_KEY] ?: ""

        val c = GlanceTheme.colors
        val ui = when (phase) {
            PHASE_CONNECTING -> {
                val retry = (detail.substringBefore('/').toIntOrNull() ?: 1) > 1
                Ui(
                    c.secondaryContainer, c.onSecondaryContainer, null,
                    context.getString(R.string.widget_connecting),
                    if (retry) context.getString(R.string.widget_attempt, detail) else doorName,
                    if (retry) context.getString(R.string.widget_connecting_attempt, detail)
                    else context.getString(R.string.widget_connecting),
                )
            }
            PHASE_AUTH -> context.getString(R.string.widget_auth).let {
                Ui(c.secondaryContainer, c.onSecondaryContainer, null, it, doorName, it)
            }
            // Padlock opening: frame animation with a ViewFlipper (widget_unlock_anim.xml).
            PHASE_UNLOCKED -> context.getString(R.string.widget_unlocked).let {
                Ui(c.primary, c.onPrimary, R.drawable.ic_lock_open, it, doorName, it, flipper = true)
            }
            PHASE_UNREACHABLE -> context.getString(R.string.widget_unreachable).let {
                Ui(c.errorContainer, c.onErrorContainer, R.drawable.ic_mobiledata_off, it, doorName, it)
            }
            PHASE_CREDENTIALS -> context.getString(R.string.widget_credentials).let {
                Ui(c.errorContainer, c.onErrorContainer, R.drawable.ic_key_off, it, doorName, it)
            }
            PHASE_ERROR -> context.getString(R.string.widget_error).let {
                Ui(c.errorContainer, c.onErrorContainer, R.drawable.ic_error, it, doorName, it)
            }
            // Idle: ic_unlock_00, the first frame of the animation (same size and position).
            else -> Ui(
                c.primaryContainer, c.onPrimaryContainer, R.drawable.ic_unlock_00,
                doorName, deviceName, doorName, slotIcon = true,
            )
        }

        // Configured: opens the door. Not configured: opens the door chooser FOR THIS widget, so after a
        // launcher resync there is no need to remove it and add it again.
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(LocalGlanceId.current)
        val click = if (ref != null && device != null) {
            actionStartActivity(OpenDoorActivity.intent(context, listOf(ref)))
        } else {
            actionStartActivity(
                Intent(context, WidgetConfigActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            )
        }
        val size = LocalSize.current
        val compact = size.width < 100.dp // a single column
        val tiny = size.height < 64.dp // a single very low row: the title goes down to one line
        // The icon uses the available space: in portrait a cell is ~77 dp, no need to shrink it.
        val iconSize: Dp = when {
            !compact -> 24.dp
            size.height >= 72.dp -> 24.dp
            size.height >= 64.dp -> 20.dp
            else -> 16.dp
        }

        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(ui.bg)
                .cornerRadius(if (compact) 16.dp else 24.dp)
                .padding(if (compact) 4.dp else 8.dp)
                .clickable(click),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The icon slot ALWAYS has the same size (30x28 at the scale of the 24 icon: the room needed by the
            // raised, rotated shackle), so neither the icon nor the text move when the state changes.
            Box(
                modifier = GlanceModifier.width(iconSize * (30f / 24f)).height(iconSize * (28f / 24f)),
                contentAlignment = Alignment.Center,
            ) {
                if (ui.flipper) {
                    // Padlock opening frame by frame: widget_unlock_anim.xml (ViewFlipper with autoStart).
                    // The colour comes from Glance's dynamic theme, so it is applied to each frame at runtime.
                    val argb = ui.fg.getColor(context).toArgb()
                    val frames = RemoteViews(context.packageName, R.layout.widget_unlock_anim)
                    for (i in 0 until UNLOCK_FRAMES) {
                        val frameId = context.resources.getIdentifier("uf_$i", "id", context.packageName)
                        frames.setInt(frameId, "setColorFilter", argb)
                    }
                    AndroidRemoteViews(remoteViews = frames, modifier = GlanceModifier.fillMaxSize())
                } else if (ui.icon == null) {
                    // Connecting/signing in: small spinner in place of the icon.
                    CircularProgressIndicator(color = ui.fg, modifier = GlanceModifier.size(iconSize - 4.dp))
                } else {
                    Image(
                        provider = ImageProvider(ui.icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(ui.fg),
                        // Idle, the drawing is already 30x28 and fills the slot: identical to the first frame.
                        modifier = if (ui.slotIcon) GlanceModifier.fillMaxSize() else GlanceModifier.size(iconSize),
                    )
                }
            }
            if (compact) {
                Text(
                    ui.compactText,
                    maxLines = if (tiny) 1 else 2,
                    style = TextStyle(color = ui.fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                )
                // The controller name stays in the single column view too.
                Text(
                    device?.name ?: context.getString(R.string.widget_choose_door),
                    maxLines = 1,
                    style = TextStyle(color = ui.fg, fontSize = 9.sp, textAlign = TextAlign.Center),
                )
            } else {
                Text(ui.label, maxLines = 1, style = TextStyle(color = ui.fg, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Text(ui.sub, maxLines = 1, style = TextStyle(color = ui.fg, fontSize = 10.sp))
            }
        }
    }

    companion object {
        val REF_KEY = stringPreferencesKey("doorRef")
        val PHASE_KEY = stringPreferencesKey("phase")
        val DETAIL_KEY = stringPreferencesKey("phaseDetail")
        val UNTIL_KEY = longPreferencesKey("phaseUntil")
        val REVISION_KEY = longPreferencesKey("revision")

        const val UNLOCK_FRAMES = 56 // number of ImageViews in widget_unlock_anim.xml

        const val ACTION_REFRESH = "io.github.a13ssandr0.knockunlock.REFRESH_WIDGETS"

        const val PHASE_IDLE = "idle"
        const val PHASE_CONNECTING = "connecting"
        const val PHASE_AUTH = "auth"
        const val PHASE_UNLOCKED = "unlocked"
        const val PHASE_UNREACHABLE = "unreachable"
        const val PHASE_CREDENTIALS = "credentials"
        const val PHASE_ERROR = "error"

        suspend fun bind(context: Context, glanceId: GlanceId, ref: DoorRef) {
            updateAppWidgetState(context, glanceId) { it[REF_KEY] = ref.encode() }
            DoorWidget().update(context, glanceId)
        }

        /**
         * Redraws every widget after something outside its state changed (devices, labels, language): Glance
         * redraws only when the state changes. Own scope, so it survives the screen that asked for it.
         */
        fun refresh(context: Context): Job {
            val app = context.applicationContext
            return CoroutineScope(Dispatchers.Default).launch {
                for (id in GlanceAppWidgetManager(app).getGlanceIds(DoorWidget::class.java)) {
                    updateAppWidgetState(app, id) { it[REVISION_KEY] = System.currentTimeMillis() }
                    DoorWidget().update(app, id)
                }
            }
        }
    }
}

class DoorWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DoorWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_LOCALE_CHANGED -> DoorWidget.refresh(context)
            // Our own alarm: keep the process alive until the redraw is done.
            DoorWidget.ACTION_REFRESH -> goAsync().let { pending ->
                DoorWidget.refresh(context).invokeOnCompletion { pending.finish() }
            }
        }
    }
}
