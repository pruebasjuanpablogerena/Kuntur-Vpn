package com.kuntur.core

data class ServerStats(
    val successes: Int = 0,
    val failures: Int = 0,
    val lastFailureAt: Long = 0,
    val lastSuccessAt: Long = 0,
    val ewmaConnectMs: Double = 0.0,
    val ewmaMbps: Double = 0.0,
)

/** Memoria local: aprende qué servidores te funcionan. Nada sale del dispositivo. */
class LearningStore(private val storage: KeyValueStorage) {
    private val stats = HashMap<String, ServerStats>()

    init {
        storage.getString("stats")?.lineSequence()?.forEach { line ->
            val p = line.split(';')
            if (p.size == 7) {
                stats[p[0]] = ServerStats(
                    p[1].toIntOrNull() ?: 0, p[2].toIntOrNull() ?: 0,
                    p[3].toLongOrNull() ?: 0, p[4].toLongOrNull() ?: 0,
                    p[5].toDoubleOrNull() ?: 0.0, p[6].toDoubleOrNull() ?: 0.0,
                )
            }
        }
    }

    fun statsFor(id: String): ServerStats = stats[id] ?: ServerStats()

    fun recordSuccess(id: String, connectMs: Long, mbps: Double?) {
        val s = statsFor(id)
        val a = 0.3
        stats[id] = s.copy(
            successes = s.successes + 1,
            lastSuccessAt = currentTimeMillis(),
            ewmaConnectMs = if (s.ewmaConnectMs == 0.0) connectMs.toDouble() else a * connectMs + (1 - a) * s.ewmaConnectMs,
            ewmaMbps = when {
                mbps == null -> s.ewmaMbps
                s.ewmaMbps == 0.0 -> mbps
                else -> a * mbps + (1 - a) * s.ewmaMbps
            },
        )
        save()
    }

    fun recordFailure(id: String) {
        val s = statsFor(id)
        stats[id] = s.copy(failures = s.failures + 1, lastFailureAt = currentTimeMillis())
        save()
    }

    private fun save() {
        val text = stats.entries
            .sortedByDescending { maxOf(it.value.lastSuccessAt, it.value.lastFailureAt) }
            .take(500)
            .joinToString("\n") { (id, s) ->
                "$id;${s.successes};${s.failures};${s.lastFailureAt};${s.lastSuccessAt};${s.ewmaConnectMs};${s.ewmaMbps}"
            }
        storage.putString("stats", text)
    }
}
