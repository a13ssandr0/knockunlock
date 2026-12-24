// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.net.DhipSession
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

class ProtocolTest {
    @Test
    fun doorRefRoundTripAndGarbage() {
        assertEquals(DoorRef("a-b", 2), DoorRef.decode(DoorRef("a-b", 2).encode()))
        for (bad in listOf("", "x", ":1", "a:", "a:b")) assertNull(bad, DoorRef.decode(bad))
    }

    /** Against a fake server on localhost: no real controller is ever contacted. */
    @Test
    fun dhipPacketFormat() {
        ServerSocket(0).use { server ->
            var header = ByteArray(0)
            var body = ""
            val fake = thread {
                server.accept().use { s ->
                    val input = DataInputStream(s.getInputStream())
                    header = ByteArray(32).also(input::readFully)
                    val len = ByteBuffer.wrap(header, 16, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    body = String(ByteArray(len).also(input::readFully))
                    val reply = """{"result":true}""".toByteArray()
                    val h = ByteBuffer.allocate(32).putLong(0x2000000044484950L).order(ByteOrder.LITTLE_ENDIAN)
                    h.putInt(16, reply.size)
                    s.getOutputStream().write(h.array() + reply)
                }
            }
            Socket("127.0.0.1", server.localPort).use {
                it.soTimeout = 5000
                val session = DhipSession(it).apply { sessionId = 7 }
                assertEquals(true, session.call("m", JSONObject().put("p", 1), 9).getBoolean("result"))
            }
            fake.join(5000)

            val le = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x2000000044484950L, ByteBuffer.wrap(header).long)
            assertEquals(7, le.getInt(8))
            assertEquals(1, le.getInt(12))
            assertEquals(body.length, le.getInt(16))
            assertEquals(body.length, le.getInt(24))
            val json = JSONObject(body)
            assertEquals("m", json.getString("method"))
            assertEquals(7, json.getInt("session"))
            assertEquals(9, json.getInt("object"))
            assertEquals(1, json.getJSONObject("params").getInt("p"))
        }
    }
}
