// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM with non-exportable keys in the Android Keystore. Format: IV (12 bytes) + ciphertext.
 *
 * Two keys:
 *  - [Key.META]: non-secret data (name, IP, doors), no authentication required;
 *  - [Key.SECRETS]: username and password. The key can be used (even to encrypt) only within
 *    [AUTH_WINDOW_SECONDS] of a successful fingerprint/face or PIN/pattern verification, so without
 *    it the credentials cannot be read, even with the app compromised or the file copied elsewhere.
 *    Outside the window the Keystore throws UserNotAuthenticatedException.
 */
object KeystoreCrypto {
    enum class Key(val alias: String, val needsAuth: Boolean) {
        META("knockunlock_meta_key", false),
        SECRETS("knockunlock_secrets_key", true),
    }

    /** Short on purpose: credentials are decrypted right after the verification, never later. */
    const val AUTH_WINDOW_SECONDS = 15
    private const val PROVIDER = "AndroidKeyStore"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_LEN = 12

    private fun key(k: Key): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(k.alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            k.alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (k.needsAuth) {
            spec.setUserAuthenticationRequired(true)
            // The PIN is accepted as a fallback anyway, so adding a fingerprint does not invalidate the key.
            spec.setInvalidatedByBiometricEnrollment(false)
            if (Build.VERSION.SDK_INT >= 30) {
                spec.setUserAuthenticationParameters(
                    AUTH_WINDOW_SECONDS,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                spec.setUserAuthenticationValidityDurationSeconds(AUTH_WINDOW_SECONDS)
            }
        }
        gen.init(spec.build())
        return gen.generateKey()
    }

    fun encrypt(k: Key, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key(k))
        return c.iv + c.doFinal(plain)
    }

    fun decrypt(k: Key, data: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, key(k), GCMParameterSpec(128, data.copyOfRange(0, IV_LEN)))
        return c.doFinal(data, IV_LEN, data.size - IV_LEN)
    }
}
