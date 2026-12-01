package com.kuntur.core.dns

/** Lectura y respuesta de paquetes DNS. Portado de AdBlockFilm a Kotlin común (Android y Windows). */
object DnsPacket {

    /** Devuelve (nombre en minúsculas, offset del final de la sección Question) o null si no es válido. */
    fun parseQuestion(d: ByteArray): Pair<String, Int>? {
        if (d.size < 17) return null
        val qd = ((d[4].toInt() and 0xFF) shl 8) or (d[5].toInt() and 0xFF)
        if (qd < 1) return null
        var pos = 12
        val sb = StringBuilder()
        while (true) {
            if (pos >= d.size) return null
            val len = d[pos].toInt() and 0xFF
            if (len == 0) { pos++; break }
            if ((len and 0xC0) != 0 || pos + 1 + len > d.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(d.decodeToString(pos + 1, pos + 1 + len))
            pos += 1 + len
        }
        if (pos + 4 > d.size) return null
        return Pair(sb.toString().lowercase(), pos + 4)
    }

    /** Responde 127.0.0.1 (A) / ::1 (AAAA) para que la conexión bloqueada falle al instante. */
    fun sinkhole(q: ByteArray, qEnd: Int): ByteArray {
        val qtype = ((q[qEnd - 4].toInt() and 0xFF) shl 8) or (q[qEnd - 3].toInt() and 0xFF)
        val rdata: ByteArray? = when (qtype) {
            1 -> byteArrayOf(127, 0, 0, 1)
            28 -> ByteArray(16).also { it[15] = 1 }
            else -> null
        }
        val extra = if (rdata != null) 12 + rdata.size else 0
        val r = ByteArray(qEnd + extra)
        q.copyInto(r, 0, 0, qEnd)
        r[2] = 0x81.toByte() // QR=1, RD=1
        r[3] = 0x80.toByte() // RA=1, RCODE=0
        r[4] = 0; r[5] = 1
        r[6] = 0; r[7] = (if (rdata != null) 1 else 0).toByte()
        r[8] = 0; r[9] = 0; r[10] = 0; r[11] = 0
        if (rdata != null) {
            var o = qEnd
            r[o++] = 0xC0.toByte(); r[o++] = 0x0C           // puntero al nombre
            r[o++] = (qtype shr 8).toByte(); r[o++] = qtype.toByte()
            r[o++] = 0; r[o++] = 1                          // clase IN
            r[o++] = 0; r[o++] = 0; r[o++] = 0; r[o++] = 5  // TTL 5 s
            r[o++] = 0; r[o++] = rdata.size.toByte()
            rdata.copyInto(r, o)
        }
        return r
    }
}

/** Decide si un dominio (o cualquiera de sus padres) está bloqueado. */
class DomainMatcher(private val blocked: Set<String>) {
    fun isBlocked(name: String): Boolean {
        var d = name
        while (true) {
            if (d in blocked) return true
            val i = d.indexOf('.')
            if (i < 0) return false
            d = d.substring(i + 1)
        }
    }
}

/** DNS externo que ya filtra por su cuenta (bloqueo de anuncios, rastreadores y malware). */
enum class DnsUpstream(val title: String, val desc: String, val servers: List<String>) {
    ADGUARD("AdGuard", "Bloquea anuncios, rastreadores y sitios maliciosos", listOf("94.140.14.14", "94.140.15.15")),
    CLOUDFLARE_SECURITY("Cloudflare Seguridad", "Bloquea malware y phishing", listOf("1.1.1.2", "1.0.0.2")),
    QUAD9("Quad9", "Bloquea dominios maliciosos conocidos", listOf("9.9.9.9", "149.112.112.112")),
    PLAIN("Sin filtro", "Cloudflare estándar, sin bloqueo", listOf("1.1.1.1", "1.0.0.1")),
}
