package com.example.vpn

import com.example.data.model.TrafficStats
import com.example.data.model.TunnelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object VpnRuntimeState {
    private val _tunnelState = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    val tunnelState: StateFlow<TunnelState> = _tunnelState.asStateFlow()

    private val _trafficStats = MutableStateFlow(TrafficStats())
    val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

    fun setState(state: TunnelState) {
        _tunnelState.value = state
    }

    fun updateTraffic(stats: TrafficStats) {
        _trafficStats.value = stats
    }

    fun resetTraffic() {
        _trafficStats.value = TrafficStats()
    }
}
