package com.orbiteq.app.service

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.orbiteq.app.R
import com.orbiteq.app.data.OrbitEngineRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class OrbitAutopilotTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listeningJob: Job? = null
    private var clickJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        OrbitEngineRepository.init(applicationContext)
        syncTile()
        listeningJob?.cancel()
        listeningJob = tileScope.launch {
            OrbitEngineRepository.uiState
                .map { it.settings.autoProfileEnabled to it.activeMode.name }
                .distinctUntilChanged()
                .collect { syncTile() }
        }
    }

    override fun onStopListening() {
        listeningJob?.cancel()
        listeningJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listeningJob?.cancel()
        clickJob?.cancel()
        tileScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        OrbitEngineRepository.init(applicationContext)
        if (OrbitEngineRepository.isInitialSettingsLoaded()) {
            toggleAutopilot()
        } else if (clickJob?.isActive != true) {
            clickJob = tileScope.launch {
                OrbitEngineRepository.awaitInitialSettingsLoaded(1500L)
                toggleAutopilot()
            }
        }
    }

    private fun toggleAutopilot() {
        val current = OrbitEngineRepository.uiState.value.settings.autoProfileEnabled
        OrbitEngineRepository.setAutoProfileEnabled(!current)
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val state = OrbitEngineRepository.uiState.value
        val active = state.settings.autoProfileEnabled
        val label = getString(R.string.qs_tile_autopilot_label)
        val subtitleText = if (active) {
            state.activeMode.name
        } else {
            getString(R.string.qs_tile_state_off)
        }
        tile.label = label
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_orbit)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.contentDescription = "$label - $subtitleText"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitleText
        }
        tile.updateTile()
    }
}
