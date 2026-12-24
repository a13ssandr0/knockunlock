// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.data

import android.content.Context
import io.github.a13ssandr0.knockunlock.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A door of a controller. [index] is the real one used as DoorIndex in the protocol.
 * The default name ("Door N") is NOT saved: it depends on the language and is computed on display
 * with [displayName]; [label] is the label chosen by the user.
 */
data class Door(
    val index: Int,
    val label: String? = null,
    val hidden: Boolean = false,
) {
    fun toJson() = JSONObject()
        .put("index", index)
        .put("label", label ?: JSONObject.NULL).put("hidden", hidden)

    companion object {
        fun fromJson(o: JSONObject) = Door(
            index = o.getInt("index"),
            label = if (o.isNull("label")) null else o.optString("label"),
            hidden = o.optBoolean("hidden", false),
        )
    }
}

/** Default door name in the current language. */
fun defaultDoorName(context: Context, index: Int): String = context.getString(R.string.door_default_name, index + 1) // shown from 1, the protocol counts from 0

/** The user's label, otherwise the default name in the current language. */
fun Door.displayName(context: Context): String =
    label?.takeIf { it.isNotBlank() } ?: defaultDoorName(context, index)

data class Device(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int = 37777,
    val user: String,
    val password: String,
    val doors: List<Door> = emptyList(),
) {
    /** NON-secret data (list, tiles, widgets): username and password are left out. */
    fun toMetaJson() = JSONObject()
        .put("id", id).put("name", name).put("host", host).put("port", port)
        .put("doors", JSONArray(doors.map { it.toJson() }))

    /** Secrets only: they go into a file encrypted with the key that requires the fingerprint. */
    fun secretsJson() = JSONObject().put("user", user).put("password", password)

    companion object {
        /** Device without secrets (empty username/password): for lists, tiles and widgets. */
        fun fromMetaJson(o: JSONObject): Device {
            val arr = o.optJSONArray("doors") ?: JSONArray()
            return Device(
                id = o.getString("id"), name = o.getString("name"),
                host = o.getString("host"), port = o.optInt("port", 37777),
                user = "", password = "",
                doors = (0 until arr.length()).map { Door.fromJson(arr.getJSONObject(it)) },
            )
        }
    }
}

/** Reference to a door of a device: this is what tiles and widgets store. */
data class DoorRef(val deviceId: String, val doorIndex: Int) {
    fun encode() = "$deviceId:$doorIndex"

    companion object {
        fun decode(s: String): DoorRef? {
            val i = s.lastIndexOf(':')
            if (i <= 0) return null
            val idx = s.substring(i + 1).toIntOrNull() ?: return null
            return DoorRef(s.substring(0, i), idx)
        }
    }
}
