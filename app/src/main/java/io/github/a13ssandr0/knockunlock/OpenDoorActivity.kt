// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.net.DahuaClient
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Transparent activity with no UI, single entry point of tiles and widgets:
 * biometrics -> open the given doors -> Toast with the result -> close.
 * Nothing is opened if the user does not pass the verification.
 */
class OpenDoorActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recreated (e.g. after process death): never send the command again, and do not stay on screen.
        if (savedInstanceState != null) {
            finish()
            return
        }
        // A previous instance, destroyed by Home, may still be opening: never send a second command meanwhile.
        if (opening) {
            Toast.makeText(this, getString(R.string.err_open_in_progress), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val refs = intent.getStringArrayExtra(EXTRA_REFS)?.mapNotNull { DoorRef.decode(it) }.orEmpty()
        if (refs.isEmpty()) {
            Toast.makeText(this, getString(R.string.err_no_doors_configured), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        BiometricGate.unlockThen(
            this, getString(R.string.auth_subtitle_open),
            onOk = {
                // Not tied to the activity: going Home destroys it, and the result must still be shown.
                val app = applicationContext
                opening = true
                scope.launch {
                    try {
                        val r = DahuaClient.openDoors(refs, WidgetStatus.callback(app))
                        Toast.makeText(app, r.getOrElse { it.message ?: app.getString(R.string.error_generic) }, Toast.LENGTH_LONG)
                            .show()
                    } finally {
                        opening = false
                        finish()
                    }
                }
            },
            onFail = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                finish()
            }
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A second tap while the first opening is still running: say so, never queue a command.
        Toast.makeText(this, getString(R.string.err_open_in_progress), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val EXTRA_REFS = "refs"

        private val scope = MainScope()
        private var opening = false // main thread only

        fun intent(context: Context, refs: List<DoorRef>): Intent =
            Intent(context, OpenDoorActivity::class.java)
                .putExtra(EXTRA_REFS, refs.map { it.encode() }.toTypedArray())
    }
}
