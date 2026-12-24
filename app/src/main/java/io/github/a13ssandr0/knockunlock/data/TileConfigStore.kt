// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.data

import android.content.Context
import org.json.JSONArray

/** Which door(s) each of the [COUNT] tiles opens. References only (no secrets), in clear text. */
class TileConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tiles", Context.MODE_PRIVATE)

    fun get(tile: Int): List<DoorRef> {
        val raw = prefs.getString(key(tile), null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { DoorRef.decode(arr.getString(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun set(tile: Int, refs: List<DoorRef>) {
        prefs.edit().putString(key(tile), JSONArray(refs.map { it.encode() }).toString()).apply()
    }

    private fun key(tile: Int) = "tile_$tile"

    companion object {
        const val COUNT = 25
    }
}
