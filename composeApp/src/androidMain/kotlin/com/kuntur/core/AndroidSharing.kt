package com.kuntur.core

import com.kuntur.proxy.NetInterfaces
import com.kuntur.proxy.ProxyCheck
import com.kuntur.proxy.ProxyServer
import java.io.IOException

internal class AndroidSharingBackend : SharingBackend {
    private var server: ProxyServer? = null

    override fun interfaces(): List<SharingIface> =
        NetInterfaces.candidates().map { SharingIface(it.name, it.ip, it.hotspotLike) }

    override fun start(
        ips: List<String>,
        port: Int,
        user: String?,
        pass: String?,
        isBlocked: (String) -> Boolean,
        egressAllowed: () -> Boolean,
        onBlocked: (String) -> Unit,
    ): String? {
        stop()
        val egress = egressAllowed
        val blocked = isBlocked
        val policy = object : ProxyServer.Policy {
            override fun egressAllowed(): Boolean = egress()
            override fun hostAllowed(host: String): Boolean = !blocked(host)
        }
        val blockedCb = onBlocked
        val s = ProxyServer(ProxyServer.Config(ips, port, user, pass), policy)
        s.setListener(ProxyServer.Listener { host -> blockedCb(host) })
        return try {
            s.start()
            server = s
            null
        } catch (e: IOException) {
            s.close()
            "No se pudo abrir el puerto $port (${e.message}). Prueba con otro número."
        } catch (e: Exception) {
            s.close()
            "No se pudo iniciar el compartir: ${e.message}"
        }
    }

    override fun stop() {
        server?.close()
        server = null
    }

    override fun selfTest(ip: String, port: Int, user: String?, pass: String?): String =
        ProxyCheck.fetchIp(ip, port, user, pass, 10_000)

    override fun isRunning(): Boolean = server?.isRunning == true

    override fun stats(): SharingStats {
        val s = server?.stats() ?: return SharingStats()
        return SharingStats(s.activeConnections, s.totalConnections, s.blocked, s.refusedNoVpn, s.bytesUp, s.bytesDown, s.devices)
    }
}
