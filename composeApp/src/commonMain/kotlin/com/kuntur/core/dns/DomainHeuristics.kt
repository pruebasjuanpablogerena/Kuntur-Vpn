package com.kuntur.core.dns

import kotlin.math.ln
import kotlin.math.min

/**
 * Detección local de dominios sospechosos (sin enviar nada a nadie).
 * Mira el nombre principal (no los subdominios de CDN) y suma señales típicas de malware
 * y phishing: nombres aleatorios, muchos números, TLD de riesgo, marcas con guiones, etc.
 */
object DomainHeuristics {
    data class Verdict(val score: Double, val reasons: List<String>) {
        val suspicious: Boolean get() = score >= SUSPICIOUS
    }

    const val SUSPICIOUS = 0.6

    /** Para bloquear de verdad se exige más evidencia que para solo avisar. */
    const val BLOCK = 0.8

    private val RISKY_TLDS = setOf(
        "zip", "top", "xyz", "click", "country", "gq", "tk", "ml", "cf", "ga", "work", "loan",
        "icu", "cyou", "rest", "monster", "buzz", "support", "mov",
    )
    private val BAIT = listOf("paypal", "bank", "login", "secure", "verify", "update", "wallet", "account", "signin", "support")
    private val SECOND_LEVEL = setOf("co", "com", "org", "net", "gov", "edu", "ac")

    fun assess(domain: String): Verdict {
        val labels = domain.lowercase().trim('.').split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return Verdict(0.0, emptyList())

        val tld = labels.last()
        var idx = labels.size - 2
        if (labels.size >= 3 && labels[idx] in SECOND_LEVEL && tld.length == 2) idx--
        val main = labels[idx]

        var score = 0.0
        val why = mutableListOf<String>()

        if (main.length >= 12 && entropy(main) > 3.5) { score += 0.35; why += "nombre aleatorio" }
        if (main.length >= 20) { score += 0.20; why += "nombre muy largo" }
        val digits = main.count { it.isDigit() }
        if (main.length >= 6 && digits.toDouble() / main.length > 0.3) { score += 0.20; why += "muchos números" }
        if (maxConsonantRun(main) >= 6) { score += 0.15; why += "letras sin sentido" }
        if (tld in RISKY_TLDS) { score += 0.15; why += "terminación de riesgo (.$tld)" }
        if (main.startsWith("xn--")) { score += 0.20; why += "caracteres que imitan otro sitio" }
        if (main.count { it == '-' } >= 3) { score += 0.15; why += "muchos guiones" }
        if (main.contains('-') && BAIT.any { main.contains(it) }) { score += 0.25; why += "imita un servicio conocido" }
        if (labels.size >= 6) { score += 0.10; why += "demasiados subdominios" }

        return Verdict(min(score, 1.0), why)
    }

    private fun entropy(s: String): Double {
        val counts = s.groupingBy { it }.eachCount()
        var h = 0.0
        for (n in counts.values) {
            val p = n.toDouble() / s.length
            h -= p * (ln(p) / ln(2.0))
        }
        return h
    }

    private fun maxConsonantRun(s: String): Int {
        var best = 0
        var run = 0
        for (c in s) {
            if (c in 'a'..'z' && c !in "aeiouy") { run++; if (run > best) best = run } else run = 0
        }
        return best
    }
}
