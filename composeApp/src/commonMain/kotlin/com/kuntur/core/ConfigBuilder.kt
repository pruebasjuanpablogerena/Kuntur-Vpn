package com.kuntur.core

/**
 * Arma el perfil final: el perfil ya revisado por [com.kuntur.core.vpngate.ConfigSanitizer]
 * más lo que decide la app (DNS de seguridad). Nada de esto viene del servidor.
 */
object ConfigBuilder {
    fun build(cfg: SafeConfig, dns: List<String>, extraLines: List<String> = emptyList()): String {
        val sb = StringBuilder(cfg.text)
        if (!cfg.text.endsWith("\n")) sb.append('\n')
        for (d in dns) {
            // solo direcciones IPv4 válidas: nunca texto libre
            if (Regex("^(\\d{1,3}\\.){3}\\d{1,3}$").matches(d)) sb.append("dhcp-option DNS ").append(d).append('\n')
        }
        for (l in extraLines) sb.append(l).append('\n')
        return sb.toString()
    }
}
