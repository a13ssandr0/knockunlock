// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.net.Phase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Brings the progress of an opening (connecting, signing in, unlocked, errors) to the widgets bound to that door.
 *
 * Updates go through ONE queue with a single consumer, so phases appear in the order they happen. Transient
 * states (unlocked and errors) last [HOLD_MS], then the widget goes back to normal; if another operation
 * started meanwhile, the automatic revert does not override it (it compares the deadline).
 *
 * The opening padlock is not an animated icon (a widget is a remote view and does not start animations):
 * it is a ViewFlipper with autoStart that plays the frames by itself, see widget_unlock_anim.xml. Tested on One UI.
 */
object WidgetStatus {
    private const val HOLD_MS = 5_000L

    /** Deadline of the in-progress phases, well above the connection retries, so a killed process leaves no spinner. */
    private const val BUSY_MS = 60_000L

    /** [ref] null = all widgets; [phase] null = back to normal (only for visual tests, see [preview]). */
    private class Event(val ctx: Context, val ref: DoorRef?, val phase: Phase?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<Event>(Channel.UNLIMITED)

    init {
        scope.launch { for (e in queue) runCatching { apply(e) } }
    }

    /** Callback to pass to DahuaClient.openDoors: it can be called from any thread. */
    fun callback(context: Context): (DoorRef, Phase) -> Unit {
        val app = context.applicationContext
        return { ref, phase -> queue.trySend(Event(app, ref, phase)) }
    }

    /**
     * FOR VISUAL TESTS ONLY (used by the debug build command): shows a phase on ALL widgets without contacting
     * any controller and without sending any command. A null [phase] puts the widgets back to normal.
     */
    fun preview(context: Context, phase: Phase?) {
        queue.trySend(Event(context.applicationContext, null, phase))
    }

    private suspend fun apply(e: Event) {
        when (val p = e.phase) {
            null -> set(e, DoorWidget.PHASE_IDLE, "", hold = false)
            is Phase.Connecting -> set(e, DoorWidget.PHASE_CONNECTING, "${p.attempt}/${p.of}", hold = false)
            Phase.Authenticating -> set(e, DoorWidget.PHASE_AUTH, "", hold = false)
            Phase.Unlocked -> set(e, DoorWidget.PHASE_UNLOCKED, "", hold = true) // the ViewFlipper animates by itself, 5 s
            is Phase.Failed -> set(
                e,
                when (p.kind) {
                    Phase.Kind.UNREACHABLE -> DoorWidget.PHASE_UNREACHABLE
                    Phase.Kind.CREDENTIALS -> DoorWidget.PHASE_CREDENTIALS
                    Phase.Kind.OTHER -> DoorWidget.PHASE_ERROR
                },
                p.message,
                hold = true, // the error stays visible for 5 s, then the widget goes back to normal
            )
        }
    }

    private suspend fun set(e: Event, key: String, detail: String, hold: Boolean) {
        val until = when {
            hold -> System.currentTimeMillis() + HOLD_MS
            key != DoorWidget.PHASE_IDLE -> System.currentTimeMillis() + BUSY_MS
            else -> 0L
        }
        if (!hold && until > 0) redrawAt(e.ctx, until + 1_000)
        for (id in GlanceAppWidgetManager(e.ctx).getGlanceIds(DoorWidget::class.java)) {
            val prefs = getAppWidgetState(e.ctx, PreferencesGlanceStateDefinition, id)
            if (e.ref != null && prefs[DoorWidget.REF_KEY] != e.ref.encode()) continue
            updateAppWidgetState(e.ctx, id) {
                it[DoorWidget.PHASE_KEY] = key
                it[DoorWidget.DETAIL_KEY] = detail
                it[DoorWidget.UNTIL_KEY] = until
            }
            DoorWidget().update(e.ctx, id)
            if (hold) scope.launch {
                delay(HOLD_MS)
                runCatching { revert(e.ctx, id, until) }
            }
        }
    }

    /** Redraws at the deadline through the system, so it happens even if this process has been killed. */
    private fun redrawAt(ctx: Context, at: Long) {
        val intent = Intent(ctx, DoorWidgetReceiver::class.java).setAction(DoorWidget.ACTION_REFRESH)
        ctx.getSystemService(AlarmManager::class.java).set(
            AlarmManager.RTC, at,
            PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
    }

    /** Goes back to normal, but only if no newer operation has changed the widget. */
    private suspend fun revert(ctx: Context, id: GlanceId, until: Long) {
        val prefs = getAppWidgetState(ctx, PreferencesGlanceStateDefinition, id)
        if (prefs[DoorWidget.UNTIL_KEY] != until) return
        updateAppWidgetState(ctx, id) {
            it[DoorWidget.PHASE_KEY] = DoorWidget.PHASE_IDLE
            it[DoorWidget.DETAIL_KEY] = ""
            it[DoorWidget.UNTIL_KEY] = 0L
        }
        DoorWidget().update(ctx, id)
    }
}
