// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.SessionLock

/** Fingerprint/face with PIN as fallback. [subtitle] explains what is being authorised. */
object BiometricGate {
    /**
     * To USE the credentials (open doors, read doors): if the session is unlocked it goes on without asking,
     * otherwise it verifies. Sensitive operations (view/edit/save/delete, export/import) use [ask] instead,
     * which verifies again even when unlocked.
     */
    fun unlockThen(
        activity: FragmentActivity,
        subtitle: String,
        onOk: () -> Unit,
        onFail: (String) -> Unit,
    ) {
        if (SessionLock.isUnlocked()) {
            onOk()
            return
        }
        ask(activity, subtitle, onOk, onFail)
    }

    fun ask(
        activity: FragmentActivity,
        subtitle: String,
        onOk: () -> Unit,
        onFail: (String) -> Unit,
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    // Any verification unlocks the whole app, not just the operation that asked for it.
                    SessionLock.unlock(DeviceStore.get(activity))
                    onOk()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                    onFail(errString.toString())
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.auth_title))
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }
}
