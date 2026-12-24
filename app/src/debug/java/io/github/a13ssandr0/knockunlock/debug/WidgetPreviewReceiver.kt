// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.a13ssandr0.knockunlock.WidgetStatus
import io.github.a13ssandr0.knockunlock.net.Phase

/**
 * DEBUG ONLY. Shows a phase on every widget to check how it looks, without contacting any controller
 * and without sending any command (it cannot open doors).
 *
 *   adb shell am broadcast -a io.github.a13ssandr0.knockunlock.debug.WIDGET_PREVIEW \
 *       -n io.github.a13ssandr0.knockunlock/.debug.WidgetPreviewReceiver --es phase unlocked
 *
 * phase: idle | connecting (--ei attempt N) | auth | unlocked | unreachable | credentials | error
 */
class WidgetPreviewReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val phase: Phase? = when (intent.getStringExtra("phase")) {
            "connecting" -> Phase.Connecting(intent.getIntExtra("attempt", 1), 3)
            "auth" -> Phase.Authenticating
            "unlocked" -> Phase.Unlocked
            "unreachable" -> Phase.Failed(Phase.Kind.UNREACHABLE, "preview")
            "credentials" -> Phase.Failed(Phase.Kind.CREDENTIALS, "preview")
            "error" -> Phase.Failed(Phase.Kind.OTHER, "preview")
            "idle" -> null
            else -> return
        }
        WidgetStatus.preview(context, phase)
    }
}
