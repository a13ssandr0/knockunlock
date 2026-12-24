// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.a13ssandr0.knockunlock.data.DeviceStore
import io.github.a13ssandr0.knockunlock.data.TileConfigStore
import io.github.a13ssandr0.knockunlock.data.defaultDoorName
import io.github.a13ssandr0.knockunlock.data.displayName

/**
 * Base of the 25 tiles. Each subclass only carries its index; assigned doors and names are read at runtime
 * from [TileConfigStore]/[DeviceStore]. Unconfigured tile: tapping it opens the app on the tile setup
 * screen (no door is opened).
 */
abstract class DoorTileBase(private val index: Int) : TileService() {

    /** Assigned doors, without those of deleted devices. */
    private fun refs() = DeviceStore.get(this).let { store ->
        TileConfigStore(this).get(index).filter { store.get(it.deviceId) != null }
    }

    override fun onStartListening() {
        val tile = qsTile ?: return
        val refs = refs()
        val store = DeviceStore.get(this)
        if (refs.isEmpty()) {
            tile.label = getString(R.string.tile_name, index + 1)
            tile.subtitle = getString(R.string.tile_not_configured)
        } else {
            val names = refs.map { ref ->
                val device = store.get(ref.deviceId)
                device?.doors?.firstOrNull { it.index == ref.doorIndex }?.displayName(this)
                    ?: defaultDoorName(this, ref.doorIndex)
            }
            tile.label = if (names.size == 1) names[0] else "${names[0]} +${names.size - 1}"
            tile.subtitle = store.get(refs[0].deviceId)?.name
        }
        tile.state = Tile.STATE_INACTIVE
        tile.updateTile()
    }

    // The deprecated overload is only reached below Android 14, where the new one does not exist.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() {
        val refs = refs()
        val intent = if (refs.isEmpty()) {
            // CLEAR_TASK: an app already open would otherwise come forward without going to the tile setup.
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_TILES)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        } else {
            OpenDoorActivity.intent(this, refs)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, index, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        } else {
            startActivityAndCollapse(intent)
        }
    }
}

class DoorTile0 : DoorTileBase(0)
class DoorTile1 : DoorTileBase(1)
class DoorTile2 : DoorTileBase(2)
class DoorTile3 : DoorTileBase(3)
class DoorTile4 : DoorTileBase(4)
class DoorTile5 : DoorTileBase(5)
class DoorTile6 : DoorTileBase(6)
class DoorTile7 : DoorTileBase(7)
class DoorTile8 : DoorTileBase(8)
class DoorTile9 : DoorTileBase(9)
class DoorTile10 : DoorTileBase(10)
class DoorTile11 : DoorTileBase(11)
class DoorTile12 : DoorTileBase(12)
class DoorTile13 : DoorTileBase(13)
class DoorTile14 : DoorTileBase(14)
class DoorTile15 : DoorTileBase(15)
class DoorTile16 : DoorTileBase(16)
class DoorTile17 : DoorTileBase(17)
class DoorTile18 : DoorTileBase(18)
class DoorTile19 : DoorTileBase(19)
class DoorTile20 : DoorTileBase(20)
class DoorTile21 : DoorTileBase(21)
class DoorTile22 : DoorTileBase(22)
class DoorTile23 : DoorTileBase(23)
class DoorTile24 : DoorTileBase(24)
