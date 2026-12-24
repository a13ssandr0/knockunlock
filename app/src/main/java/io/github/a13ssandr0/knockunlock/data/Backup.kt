// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-protected copy of devices (credentials included) and tile assignments, to move them to another
 * phone or install. Format: magic, salt (16), IV (12), AES-256-GCM ciphertext; the key is PBKDF2 of the
 * passphrase. Widgets are not included: they belong to the launcher.
 */
object Backup {
    const val MIN_PASSPHRASE = 8

    /** Refuse anything bigger before reading it all: a real backup is a few kilobytes. */
    const val MAX_BYTES = 1 shl 20

    private val MAGIC = "DCTL1".toByteArray()
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS = 600_000

    data class Content(val devices: List<Device>, val tiles: Map<Int, List<DoorRef>>)

    fun encrypt(content: Content, passphrase: String): ByteArray {
        val json = JSONObject()
            .put("devices", JSONArray(content.devices.map {
                it.toMetaJson().put("user", it.user).put("password", it.password)
            }))
            .put("tiles", JSONObject().apply {
                content.tiles.forEach { (i, refs) -> put("$i", JSONArray(refs.map { it.encode() })) }
            })
        val salt = ByteArray(SALT_LEN).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { SecureRandom().nextBytes(it) }
        val cipher = cipher(Cipher.ENCRYPT_MODE, passphrase, salt, iv)
        return MAGIC + salt + iv + cipher.doFinal(json.toString().toByteArray())
    }

    /** Cheap check, before asking for the passphrase. */
    fun isBackup(data: ByteArray) =
        data.size > MAGIC.size + SALT_LEN + IV_LEN && data.copyOf(MAGIC.size).contentEquals(MAGIC)

    /** Throws on a wrong passphrase, a damaged file or anything that is not a backup. */
    fun decrypt(data: ByteArray, passphrase: String): Content {
        val start = MAGIC.size + SALT_LEN + IV_LEN
        require(isBackup(data))
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val iv = data.copyOfRange(MAGIC.size + SALT_LEN, start)
        val plain = cipher(Cipher.DECRYPT_MODE, passphrase, salt, iv).doFinal(data, start, data.size - start)
        val json = JSONObject(String(plain))
        val devices = json.getJSONArray("devices")
        val tiles = json.getJSONObject("tiles")
        return Content(
            (0 until devices.length()).map {
                val o = devices.getJSONObject(it)
                Device.fromMetaJson(o).copy(user = o.getString("user"), password = o.getString("password"))
            },
            tiles.keys().asSequence().associate { key ->
                val refs = tiles.getJSONArray(key)
                key.toInt() to (0 until refs.length()).mapNotNull { DoorRef.decode(refs.getString(it)) }
            },
        )
    }

    private fun cipher(mode: Int, passphrase: String, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
    }
}
