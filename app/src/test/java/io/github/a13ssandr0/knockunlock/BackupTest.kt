// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import io.github.a13ssandr0.knockunlock.data.Backup
import io.github.a13ssandr0.knockunlock.data.Device
import io.github.a13ssandr0.knockunlock.data.Door
import io.github.a13ssandr0.knockunlock.data.DoorRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val content = Backup.Content(
        listOf(
            Device(id = "d1", name = "Lab", host = "10.0.0.1", user = "admin", password = "s3cret \"è",
                doors = listOf(Door(0, "Aula"), Door(1, hidden = true))),
        ),
        mapOf(3 to listOf(DoorRef("d1", 0))),
    )
    private val file = Backup.encrypt(content, "correct horse")

    @Test
    fun roundTripKeepsEverything() {
        assertEquals(content, Backup.decrypt(file, "correct horse"))
    }

    @Test
    fun nothingIsReadableInTheFile() {
        val text = String(file, Charsets.ISO_8859_1)
        assertFalse(listOf("admin", "s3cret", "10.0.0.1").any { it in text })
    }

    @Test
    fun wrongPassphraseTamperingAndOtherFilesAreRejected() {
        val tampered = file.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }
        assertTrue(runCatching { Backup.decrypt(file, "wrong horse!") }.isFailure)
        assertTrue(runCatching { Backup.decrypt(tampered, "correct horse") }.isFailure)
        assertTrue(runCatching { Backup.decrypt("not a backup".toByteArray(), "correct horse") }.isFailure)
    }
}
