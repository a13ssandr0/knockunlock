// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import io.github.a13ssandr0.knockunlock.data.Device
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.data.SessionLock
import io.github.a13ssandr0.knockunlock.net.DahuaClient
import io.github.a13ssandr0.knockunlock.net.Phase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.DataInputStream
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import kotlin.concurrent.thread

/** Login and opening against a fake controller on localhost: no real controller is ever contacted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenDoorsTest {
    private val requests: MutableList<JSONObject> = Collections.synchronizedList(mutableListOf())
    private val server = ServerSocket(0)
    private val ref = DoorRef("d1", 2)

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) server.accept().use { s ->
                    val input = DataInputStream(s.getInputStream())
                    runCatching {
                        while (true) {
                            val header = ByteArray(32).also(input::readFully)
                            val len = ByteBuffer.wrap(header, 16, 4).order(ByteOrder.LITTLE_ENDIAN).int
                            val request = JSONObject(String(ByteArray(len).also(input::readFully)))
                            requests += request
                            val reply = answer(request).toString().toByteArray()
                            val h = ByteBuffer.allocate(32).putLong(0x2000000044484950L).order(ByteOrder.LITTLE_ENDIAN)
                            h.putInt(16, reply.size)
                            s.getOutputStream().write(h.array() + reply)
                        }
                    }
                }
            }
        }
    }

    private var doorAccepts = true

    private fun answer(r: JSONObject): JSONObject = when (val method = r.getString("method")) {
        "global.login" -> when (r.getJSONObject("params").getString("password")) {
            "" -> JSONObject("""{"result":false,"session":1,"params":{"realm":"fake","random":"123"}}""")
            // md5("admin:123:" + md5("admin:fake:fakepass")), computed outside the app
            "CE14F10BA0CA54300BA1424CEFC1A65D" -> JSONObject("""{"result":true,"session":1}""")
            else -> JSONObject("""{"result":false}""")
        }
        "accessControl.openDoor" -> JSONObject().put("result", doorAccepts)
        else -> JSONObject().put("result", if (method.endsWith("instance")) 5 else true)
    }

    private fun unlockWith(password: String) {
        SessionLock.unlock(DeviceStore.get(RuntimeEnvironment.getApplication()))
        SessionLock.put(
            Device(id = "d1", name = "Lab", host = "127.0.0.1", port = server.localPort, user = "admin", password = password)
        )
    }

    private fun open(): Pair<Result<String>, List<Phase>> {
        val phases = mutableListOf<Phase>()
        val result = runBlocking { DahuaClient.openDoors(listOf(ref)) { _, p -> phases += p } }
        return result to phases
    }

    private fun openCommands() = requests.filter { it.getString("method") == "accessControl.openDoor" }

    @After
    fun tearDown() {
        SessionLock.lock()
        server.close()
    }

    @Test
    fun opensTheRequestedDoorOnce() {
        unlockWith("fakepass")
        val (result, phases) = open()
        assertTrue(result.toString(), result.isSuccess)
        assertEquals(Phase.Unlocked, phases.last())
        assertEquals(2, openCommands().single().getJSONObject("params").getInt("DoorIndex"))
    }

    @Test
    fun wrongPasswordSendsNoCommand() {
        unlockWith("wrong")
        val (result, phases) = open()
        assertTrue(result.isFailure)
        assertEquals(Phase.Kind.CREDENTIALS, (phases.last() as Phase.Failed).kind)
        assertTrue(openCommands().isEmpty())
    }

    @Test
    fun rejectedDoorIsAFailure() {
        unlockWith("fakepass")
        doorAccepts = false
        val (result, phases) = open()
        assertTrue(result.isFailure)
        assertTrue(phases.last() is Phase.Failed)
    }

    @Test
    fun lockedSessionDoesNotEvenConnect() {
        unlockWith("fakepass")
        SessionLock.lock()
        assertTrue(open().first.isFailure)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun demoDeviceOpensWithoutTouchingTheNetwork() {
        SessionLock.unlock(DeviceStore.get(RuntimeEnvironment.getApplication()))
        val demo = Device(id = "d1", name = "Demo", host = "Demo", port = server.localPort, user = "a", password = "b")
        SessionLock.put(demo)
        val (result, phases) = open()
        assertTrue(result.toString(), result.isSuccess)
        assertEquals(Phase.Unlocked, phases.last())
        assertEquals(4, runBlocking { DahuaClient.discoverDoors(demo) }.getOrThrow().size)
        assertTrue(requests.isEmpty())
    }
}
