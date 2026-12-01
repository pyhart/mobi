package com.mobi.app.grab

import com.mobi.app.data.GrabLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object GrabberStatus {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _grabbed = MutableStateFlow(0)
    val grabbed: StateFlow<Int> = _grabbed.asStateFlow()

    private val _watching = MutableStateFlow(0)
    val watching: StateFlow<Int> = _watching.asStateFlow()

    private val _groups = MutableStateFlow(0)
    val groups: StateFlow<Int> = _groups.asStateFlow()

    private val _note = MutableStateFlow("Idle")
    val note: StateFlow<String> = _note.asStateFlow()

    private val _log = MutableStateFlow<List<GrabLogEntry>>(emptyList())
    val log: StateFlow<List<GrabLogEntry>> = _log.asStateFlow()

    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun setRunning(v: Boolean) {
        _running.value = v
    }

    fun setGroups(v: Int) {
        _groups.value = v
    }

    fun setWatching(v: Int) {
        _watching.value = v
    }

    fun setNote(v: String) {
        _note.value = v
    }

    fun incGrabbed() {
        _grabbed.value = _grabbed.value + 1
    }

    fun addLog(result: String, detail: String) {
        val entry = GrabLogEntry(fmt.format(Date()), result, detail)
        _log.value = (listOf(entry) + _log.value).take(30)
    }
}
