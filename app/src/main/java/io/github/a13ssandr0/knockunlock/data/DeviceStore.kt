// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.data

import android.content.Context
import android.security.keystore.UserNotAuthenticatedException
import io.github.a13ssandr0.knockunlock.AppStrings
import io.github.a13ssandr0.knockunlock.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Saved devices, on two levels:
 *  - `devices.enc`: non-secret data (name, IP, doors), visible to list/tiles/widgets;
 *  - `sec_<id>.enc`: username and password of each device, encrypted with the
 *    [KeystoreCrypto.Key.SECRETS] key, which requires fingerprint/PIN: reading or writing them
 *    only works right after a successful [BiometricGate] (15 s window).
 *
 * The [Device]s exposed by [devices] and [get] have EMPTY username/password: for the credentials
 * use [getWithSecrets], which fails if the user has not just authenticated.
 */
class DeviceStore private constructor(context: Context) {
    private val dir = context.filesDir
    private val metaFile = File(dir, "devices.enc")
    private val _devices = MutableStateFlow(loadMeta())
    val devices: StateFlow<List<Device>> = _devices.asStateFlow()

    /** Without secrets (empty username/password). */
    fun get(id: String): Device? = _devices.value.firstOrNull { it.id == id }

    /** With secrets: requires a successful biometric/PIN authentication less than 15 s old. */
    fun getWithSecrets(id: String): Result<Device> = try {
        val meta = get(id) ?: error(AppStrings.get(R.string.err_device_missing))
        val f = secretsFile(id)
        check(f.exists()) { AppStrings.get(R.string.err_credentials_not_saved) }
        val s = JSONObject(String(KeystoreCrypto.decrypt(KeystoreCrypto.Key.SECRETS, f.readBytes()), Charsets.UTF_8))
        Result.success(meta.copy(user = s.getString("user"), password = s.getString("password")))
    } catch (e: UserNotAuthenticatedException) {
        Result.failure(IllegalStateException(AppStrings.get(R.string.err_auth_expired)))
    } catch (e: IllegalStateException) {
        Result.failure(e) // our own (already localised) messages: missing device, credentials not saved
    } catch (e: Exception) {
        // Key gone/invalidated (screen lock removed or changed) or damaged file.
        Result.failure(IllegalStateException(AppStrings.get(R.string.err_credentials_undecryptable)))
    }

    /** Writes metadata and secrets. Requires a recent authentication (encrypts with the protected key). */
    @Synchronized
    fun upsert(device: Device) {
        // Secrets first: if the authentication has expired it fails without touching anything.
        val enc = KeystoreCrypto.encrypt(
            KeystoreCrypto.Key.SECRETS, device.secretsJson().toString().toByteArray(Charsets.UTF_8)
        )
        writeAtomic(secretsFile(device.id), enc)
        val meta = device.copy(user = "", password = "")
        val cur = _devices.value
        saveMeta(if (cur.any { it.id == meta.id }) cur.map { if (it.id == meta.id) meta else it } else cur + meta)
    }

    /** Updates only the door list (non-secret data): credentials are not re-encrypted, no fingerprint. */
    @Synchronized
    fun updateDoors(id: String, doors: List<Door>) {
        val cur = _devices.value
        if (cur.none { it.id == id }) return
        saveMeta(cur.map { if (it.id == id) it.copy(doors = doors) else it })
    }

    @Synchronized
    fun delete(id: String) {
        secretsFile(id).delete()
        saveMeta(_devices.value.filterNot { it.id == id })
    }

    private fun secretsFile(id: String) = File(dir, "sec_${id.filter { it.isLetterOrDigit() || it == '-' }}.enc")

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(target)) { AppStrings.get(R.string.err_save_failed) }
    }

    private fun saveMeta(list: List<Device>) {
        val json = JSONArray(list.map { it.toMetaJson() }).toString()
        writeAtomic(metaFile, KeystoreCrypto.encrypt(KeystoreCrypto.Key.META, json.toByteArray(Charsets.UTF_8)))
        _devices.value = list
    }

    private fun loadMeta(): List<Device> {
        if (!metaFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(String(KeystoreCrypto.decrypt(KeystoreCrypto.Key.META, metaFile.readBytes()), Charsets.UTF_8))
            (0 until arr.length()).map { Device.fromMetaJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList() // key lost or corrupted file: start again from an empty list
        }
    }

    companion object {
        @Volatile private var instance: DeviceStore? = null
        fun get(context: Context): DeviceStore =
            instance ?: synchronized(this) {
                instance ?: DeviceStore(context.applicationContext).also { instance = it }
            }
    }
}
