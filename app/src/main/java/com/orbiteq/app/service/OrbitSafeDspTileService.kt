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

class OrbitSafeDspTileService : TileService() {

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
                .map { it.settings.safeDspMode }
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
            toggleSafeDsp()
        } else if (clickJob?.isActive != true) {
            clickJob = tileScope.launch {
                OrbitEngineRepository.awaitInitialSettingsLoaded(1500L)
                toggleSafeDsp()
            }
        }
    }

    private fun toggleSafeDsp() {
        val current = OrbitEngineRepository.uiState.value.settings.safeDspMode
        OrbitEngineRepository.setSafeDspMode(!current)
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val active = OrbitEngineRepository.uiState.value.settings.safeDspMode
        val label = getString(R.string.qs_tile_safedsp_label)
        val subtitleText = getString(
            if (active) R.string.qs_tile_state_on else R.string.qs_tile_state_off,
        )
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
