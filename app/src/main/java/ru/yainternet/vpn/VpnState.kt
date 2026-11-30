package ru.yainternet.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Connection state shared between the VPN service and the UI (same process). */
object VpnState {
    sealed interface Status {
        data object Disconnected : Status
        data object Connecting : Status
        data class Connected(val since: Long, val serverId: String) : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Disconnected)
    val status: StateFlow<Status> = _status.asStateFlow()

    internal fun set(status: Status) {
        _status.value = status
    }

    val isActive: Boolean
        get() = _status.value is Status.Connected || _status.value is Status.Connecting
}
