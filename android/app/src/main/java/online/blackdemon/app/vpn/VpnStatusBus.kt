package online.blackdemon.app.vpn

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Статус VPN для UI и плитки быстрых настроек. */
object VpnStatusBus {
    private val _status = MutableStateFlow("stopped") // stopped | connecting | connected
    val status: StateFlow<String> = _status

    /** Какое ядро сейчас работает: "sing-box", "Xray" или null. */
    val engine = MutableStateFlow<String?>(null)

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors

    private val listeners = mutableSetOf<(String) -> Unit>()

    fun post(s: String) {
        if (s.startsWith("error:")) {
            _status.value = "stopped"
            _errors.tryEmit(s.removePrefix("error:"))
        } else {
            _status.value = s
        }
        synchronized(listeners) { listeners.toList() }.forEach { it(_status.value) }
    }

    fun listen(l: (String) -> Unit) = synchronized(listeners) { listeners += l }
    fun remove(l: (String) -> Unit) = synchronized(listeners) { listeners -= l }
}
