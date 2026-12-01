package com.kuntur

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.kuntur.core.AppHolder
import com.kuntur.core.ConnState

/** Botón en el panel de ajustes rápidos (el que baja al deslizar desde arriba). */
class KunturTileService : TileService() {

    override fun onStartListening() {
        refresh()
    }

    override fun onClick() {
        val c = AppHolder.get()
        if (c.state is ConnState.Connected) {
            c.disconnect()
        } else {
            openAndConnect()
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val st = AppHolder.get().state
        tile.state = if (st is ConnState.Connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Kuntur"
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = if (st is ConnState.Connected) st.server.countryName else "Desconectado"
        }
        tile.updateTile()
    }

    /** Conectar puede necesitar pantallas de permiso, así que se abre la app y conecta allí. */
    private fun openAndConnect() {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_CONNECT, true)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
