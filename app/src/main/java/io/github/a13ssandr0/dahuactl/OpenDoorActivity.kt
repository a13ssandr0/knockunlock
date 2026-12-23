package io.github.a13ssandr0.dahuactl

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.github.a13ssandr0.dahuactl.data.DeviceStore
import io.github.a13ssandr0.dahuactl.data.DoorRef
import io.github.a13ssandr0.dahuactl.net.DahuaClient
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
        val refs = intent.getStringArrayExtra(EXTRA_REFS)?.mapNotNull { DoorRef.decode(it) }.orEmpty()
        if (refs.isEmpty()) {
            Toast.makeText(this, getString(R.string.err_no_doors_configured), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        BiometricGate.unlockThen(
            this, getString(R.string.auth_subtitle_open), DeviceStore.get(this),
            onOk = {
                lifecycleScope.launch {
                    val r = DahuaClient.openDoors(refs, WidgetStatus.callback(this@OpenDoorActivity))
                    Toast.makeText(
                        this@OpenDoorActivity,
                        r.getOrElse { it.message ?: getString(R.string.error_generic) },
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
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

        fun intent(context: Context, refs: List<DoorRef>): Intent =
            Intent(context, OpenDoorActivity::class.java)
                .putExtra(EXTRA_REFS, refs.map { it.encode() }.toTypedArray())
    }
}
