package dev.pulsemeter.tile

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pulsemeter.speed.SpeedService

class SpeedTileService : TileService() {
    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        if (tile.state == Tile.STATE_ACTIVE) {
            stopService(Intent(this, SpeedService::class.java))
            tile.state = Tile.STATE_INACTIVE
        } else {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, SpeedService::class.java))
            else startService(Intent(this, SpeedService::class.java))
            tile.state = Tile.STATE_ACTIVE
        }
        tile.updateTile()
    }
}
