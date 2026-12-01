package com.kuntur.core

data class WeekSummary(
    val connects: Long,
    val failures: Long,
    val blocked: Long,
    val sharedBytes: Long,
)

/** Contadores por día, guardados en el dispositivo, para el resumen semanal. */
class UsageStats(private val storage: KeyValueStorage) {
    private val days = HashMap<Long, LongArray>()

    init {
        storage.getString("usage")?.lineSequence()?.forEach { line ->
            val p = line.split(';')
            if (p.size == 5) {
                val d = p[0].toLongOrNull() ?: return@forEach
                days[d] = longArrayOf(
                    p[1].toLongOrNull() ?: 0, p[2].toLongOrNull() ?: 0,
                    p[3].toLongOrNull() ?: 0, p[4].toLongOrNull() ?: 0,
                )
            }
        }
    }

    private fun today() = currentTimeMillis() / 86_400_000L
    private fun slot() = days.getOrPut(today()) { LongArray(4) }

    fun connected() { slot()[0]++; save() }
    fun failed() { slot()[1]++; save() }
    fun shared(bytes: Long, blocked: Long) {
        val s = slot()
        s[2] += blocked
        s[3] += bytes
        save()
    }

    fun week(): WeekSummary {
        val from = today() - 6
        var c = 0L; var f = 0L; var b = 0L; var s = 0L
        for ((d, v) in days) if (d >= from) { c += v[0]; f += v[1]; b += v[2]; s += v[3] }
        return WeekSummary(c, f, b, s)
    }

    private fun save() {
        val keep = today() - 60
        days.keys.filter { it < keep }.forEach { days.remove(it) }
        storage.putString("usage", days.entries.joinToString("\n") { (d, v) -> "$d;${v[0]};${v[1]};${v[2]};${v[3]}" })
    }
}
