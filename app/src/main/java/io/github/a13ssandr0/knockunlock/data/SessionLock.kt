// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.data

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.a13ssandr0.knockunlock.AppStrings
import io.github.a13ssandr0.knockunlock.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Banking-app style unlocked session. After a successful biometric/PIN verification the credentials are
 * decrypted ONCE and kept only in RAM for [TIMEOUT_MS] (absolute timeout); then the session locks again and
 * the cache is cleared. It also locks immediately when the app goes to the background or the screen turns
 * off (see KnockUnlockApp), with "Lock now", or if the process dies. At rest the credentials stay encrypted
 * with the fingerprint-protected key.
 *
 * Sensitive operations (view/edit/save/delete a device) do NOT use the session: they always verify again.
 */
object SessionLock {
    const val TIMEOUT_MS = 2 * 60 * 1000L

    private val handler = Handler(Looper.getMainLooper())
    private val cache = ConcurrentHashMap<String, Device>()
    private val errors = ConcurrentHashMap<String, String>()
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    @Volatile private var expiresAt = 0L
    private val expire = Runnable { lock() }

    fun isUnlocked(): Boolean {
        if (_unlocked.value && SystemClock.elapsedRealtime() > expiresAt) lock()
        return _unlocked.value
    }

    /** Call RIGHT after a successful BiometricGate: decrypts all credentials into RAM. */
    fun unlock(store: DeviceStore) {
        cache.clear()
        errors.clear()
        for (d in store.devices.value) {
            store.getWithSecrets(d.id)
                .onSuccess { cache[d.id] = it }
                .onFailure { errors[d.id] = it.message ?: AppStrings.get(R.string.err_credentials_unreadable) }
        }
        expiresAt = SystemClock.elapsedRealtime() + TIMEOUT_MS
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, TIMEOUT_MS)
        _unlocked.value = true
    }

    fun lock() {
        handler.removeCallbacks(expire)
        cache.clear()
        errors.clear()
        expiresAt = 0L
        _unlocked.value = false
    }

    /** Device with credentials, only while the session is unlocked. */
    fun device(id: String): Device? = if (isUnlocked()) cache[id] else null

    fun error(id: String): String? = errors[id]

    /** Keeps the cache aligned after a save (only if the session is active). */
    fun put(device: Device) {
        if (isUnlocked()) {
            cache[device.id] = device
            errors.remove(device.id)
        }
    }

    fun remove(id: String) {
        cache.remove(id)
        errors.remove(id)
    }
}
