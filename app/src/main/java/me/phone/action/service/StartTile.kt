package me.phone.action.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import me.phone.action.MainActivity
import me.phone.action.R

/**
 * Quick Settings tile that toggles the floating assistant overlay when overlay
 * access is granted, and otherwise opens the app to voice listening.
 */
class StartTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (Settings.canDrawOverlays(this)) {
            val isRunning = FloatingOverlayState.running.value
            val intent = Intent(this, FloatingAssistantService::class.java).apply {
                action = if (isRunning) FloatingAssistantService.ACTION_STOP else FloatingAssistantService.ACTION_START
            }
            runCatching {
                if (isRunning) startService(intent) else ContextCompat.startForegroundService(this, intent)
            }
            refreshTile()
        } else {
            openAppToListen()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val running = FloatingOverlayState.running.value
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.contentDescription = getString(R.string.tap_to_speak)
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAppToListen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(IncomingCommandBus.EXTRA_START_LISTENING, true)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    1001,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }
}
