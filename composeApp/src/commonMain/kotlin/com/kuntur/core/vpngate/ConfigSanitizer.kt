package com.kuntur.core.vpngate

import com.kuntur.core.SafeConfig

sealed interface SanitizeResult {
    data class Ok(val config: SafeConfig) : SanitizeResult
    data class Rejected(val reason: String) : SanitizeResult
}

/**
 * Los perfiles de VPN Gate los publican voluntarios desconocidos. Un perfil OpenVPN puede
 * ejecutar comandos en tu equipo (up, script-security, plugin...). Aquí se aplica una lista
 * blanca: lo peligroso rechaza el servidor completo; lo desconocido se descarta.
 */
object ConfigSanitizer {

    private val FORBIDDEN = setOf(
        "script-security", "up", "down", "route-up", "route-pre-down", "tls-verify", "ipchange",
        "client-connect", "client-disconnect", "learn-address", "auth-user-pass-verify", "plugin",
        "management", "management-client", "management-hold", "management-query-passwords",
        "management-external-key", "up-restart", "down-pre", "cd", "chroot", "setcon", "log",
        "log-append", "config", "daemon", "echo", "writepid", "status", "engine", "tmp-dir",
        "http-proxy-user-pass", "askpass", "pkcs12", "crl-verify", "cryptoapicert",
    )

    private val ALLOWED = setOf(
        "client", "dev", "dev-type", "proto", "remote", "remote-random", "nobind", "persist-key",
        "persist-tun", "cipher", "data-ciphers", "data-ciphers-fallback", "auth", "remote-cert-tls",
        "resolv-retry", "verb", "mute", "comp-lzo", "tun-mtu", "mssfix", "fragment", "keepalive",
        "ping", "ping-restart", "connect-retry", "connect-retry-max", "connect-timeout",
        "auth-user-pass", "key-direction", "tls-version-min", "tls-cipher", "tls-client", "float",
        "sndbuf", "rcvbuf", "reneg-sec", "auth-nocache", "explicit-exit-notify", "hand-window",
        "tran-window", "redirect-gateway", "ping-timer-rem", "pull", "tls-timeout",
    )

    private val ALLOWED_BLOCKS = setOf("ca", "cert", "key", "tls-auth", "tls-crypt", "dh")
    private val PROTOS = setOf("udp", "tcp", "udp4", "tcp4", "udp6", "tcp6", "tcp-client")
    private val HOST = Regex("^[A-Za-z0-9.:-]{1,253}$")

    fun sanitize(raw: String): SanitizeResult {
        val out = StringBuilder()
        val dropped = mutableListOf<String>()
        var block: String? = null
        var blockAllowed = false
        var hasRemote = false

        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()

            if (block != null) {
                if (line.lowercase() == "</$block>") {
                    if (blockAllowed) out.append(line).append('\n')
                    block = null
                } else if (blockAllowed) {
                    out.append(line).append('\n')
                }
                continue
            }
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue

            if (line.startsWith("<") && line.endsWith(">") && !line.startsWith("</")) {
                val tag = line.substring(1, line.length - 1).lowercase()
                block = tag
                blockAllowed = tag in ALLOWED_BLOCKS
                if (blockAllowed) out.append(line).append('\n') else dropped += "<$tag>"
                continue
            }

            val t = line.split(Regex("\\s+"))
            val d = t[0].lowercase()
            if (d == "script-security" && t.getOrNull(1) == "0") continue // inofensivo; se vuelve a agregar al final
            if (d in FORBIDDEN) return SanitizeResult.Rejected("directiva peligrosa ($d)")
            if (d !in ALLOWED) { dropped += d; continue }

            when (d) {
                "dev" -> if (t.getOrNull(1)?.startsWith("tun") != true) return SanitizeResult.Rejected("dispositivo no permitido")
                "proto" -> if (t.getOrNull(1)?.lowercase() !in PROTOS) return SanitizeResult.Rejected("protocolo no permitido")
                "cipher", "auth" -> {
                    val v = t.getOrNull(1)?.lowercase()
                    if (v == null || v == "none" || v == "null") return SanitizeResult.Rejected("sin cifrado ($d)")
                }
                "auth-user-pass" -> if (t.size > 1) return SanitizeResult.Rejected("lee archivos locales")
                "remote" -> {
                    val host = t.getOrNull(1)
                    val port = t.getOrNull(2)?.toIntOrNull()
                    if (host == null || !HOST.matches(host) || port == null || port !in 1..65535) {
                        return SanitizeResult.Rejected("servidor remoto inválido")
                    }
                    hasRemote = true
                }
            }
            out.append(line).append('\n')
        }

        if (!hasRemote) return SanitizeResult.Rejected("sin dirección remota")
        if (!out.contains("<ca>")) return SanitizeResult.Rejected("sin certificado CA integrado")
        out.append("script-security 0\n")
        return SanitizeResult.Ok(SafeConfig(out.toString(), dropped))
    }
}
