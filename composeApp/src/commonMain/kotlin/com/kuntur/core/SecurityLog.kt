package com.kuntur.core

import androidx.compose.runtime.mutableStateListOf

enum class Level { INFO, OK, WARN }

data class SecurityEvent(val time: Long, val level: Level, val text: String)

/** Registro visible de lo que hace la app para que el usuario vea qué pasa. */
class SecurityLog {
    val events = mutableStateListOf<SecurityEvent>()

    fun add(level: Level, text: String) {
        events.add(0, SecurityEvent(currentTimeMillis(), level, text))
        while (events.size > 100) events.removeAt(events.lastIndex)
    }
}
