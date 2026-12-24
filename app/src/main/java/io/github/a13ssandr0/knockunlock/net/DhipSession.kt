// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.net

import io.github.a13ssandr0.knockunlock.AppStrings
import io.github.a13ssandr0.knockunlock.R
import org.json.JSONObject
import java.io.DataInputStream
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * DHIP connection (TCP 37777): 32-byte binary header + JSON body
 * ("method"/"params"/"id"/"session"). Format verified on ASC2204B-S on 2026-12-01.
 *
 *  0  8  big-endian magic 0x2000000044484950 ("DHIP" in bytes 4-7)
 *  8  4  session id (u32 LE)        12 4 request id (u32 LE)
 * 16  4  body length (u32 LE)       20 4 zero
 * 24  4  body length repeated       28 4 zero
 */
internal class DhipSession(socket: Socket) {
    var sessionId: Long = 0
    private var reqId = 0
    private val out = socket.getOutputStream()
    private val input = DataInputStream(socket.getInputStream())

    fun call(method: String, params: JSONObject? = null, objectId: Long? = null): JSONObject {
        reqId++
        val body = JSONObject().apply {
            put("method", method)
            put("id", reqId)
            put("session", sessionId)
            if (params != null) put("params", params)
            if (objectId != null) put("object", objectId)
        }
        val payload = body.toString().toByteArray(Charsets.ISO_8859_1)
        val header = ByteBuffer.allocate(32).apply {
            order(ByteOrder.BIG_ENDIAN)
            putLong(MAGIC)
            order(ByteOrder.LITTLE_ENDIAN)
            putInt(sessionId.toInt())
            putInt(reqId)
            putInt(payload.size)
            putInt(0)
            putInt(payload.size)
            putInt(0)
        }.array()
        out.write(header)
        out.write(payload)
        out.flush()
        return readPacket()
    }

    private fun readPacket(): JSONObject {
        val header = ByteArray(32)
        input.readFully(header)
        if (header[4] != 'D'.code.toByte() || header[5] != 'H'.code.toByte() ||
            header[6] != 'I'.code.toByte() || header[7] != 'P'.code.toByte()
        ) throw IOException(AppStrings.get(R.string.err_bad_magic))
        val bodyLen = ByteBuffer.wrap(header, 16, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (bodyLen < 0 || bodyLen > 4 * 1024 * 1024) throw IOException(AppStrings.get(R.string.err_bad_length, bodyLen))
        val body = ByteArray(bodyLen)
        input.readFully(body)
        return JSONObject(String(body, Charsets.ISO_8859_1))
    }

    private companion object {
        const val MAGIC = 0x2000000044484950L
    }
}
