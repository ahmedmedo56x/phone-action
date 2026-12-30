package me.phone.action.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe handoff for user-initiated commands coming from widgets, tiles,
 * text selection actions, or voice-assistant sessions into the running app.
 */
object IncomingCommandBus {
    const val EXTRA_TEXT_COMMAND = "me.phone.action.EXTRA_TEXT_COMMAND"
    const val EXTRA_START_LISTENING = "me.phone.action.EXTRA_START_LISTENING"
    const val ACTION_WIDGET_TAP = "me.phone.action.WIDGET_TAP"

    private val _pendingCommand = MutableStateFlow<String?>(null)
    val pendingCommand: StateFlow<String?> = _pendingCommand.asStateFlow()

    private val _listenRequested = MutableStateFlow(false)
    val listenRequested: StateFlow<Boolean> = _listenRequested.asStateFlow()

    fun postCommand(command: String) {
        val clean = command.trim()
        if (clean.isNotEmpty()) _pendingCommand.value = clean
    }

    fun consumeCommand(): String? {
        val current = _pendingCommand.value
        _pendingCommand.value = null
        return current
    }

    fun requestListening() {
        _listenRequested.value = true
    }

    fun consumeListeningRequest(): Boolean {
        val current = _listenRequested.value
        _listenRequested.value = false
        return current
    }
}
