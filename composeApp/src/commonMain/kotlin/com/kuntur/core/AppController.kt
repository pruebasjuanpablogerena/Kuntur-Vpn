package com.kuntur.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kuntur.core.dns.DomainHeuristics
import com.kuntur.core.dns.DomainMatcher
import com.kuntur.core.vpngate.FetchResult
import com.kuntur.core.vpngate.ServerSources
import com.kuntur.core.vpngate.VpnGateClient
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una sola instancia durante toda la vida del proceso (el proxy debe sobrevivir a la pantalla). */
object AppHolder {
    private var instance: AppController? = null

    fun get(): AppController = instance ?: run {
        val storage = createStorage()
        AppController(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
            settings = Settings(storage),
            store = LearningStore(storage),
            usage = UsageStats(storage),
        ).also { instance = it }
    }
}

class AppController(
    private val scope: CoroutineScope,
    val settings: Settings,
    private val store: LearningStore,
    val usage: UsageStats,
    private val client: VpnGateClient = VpnGateClient(),
    private val engine: VpnEngine = createVpnEngine(),
    private val backend: SharingBackend = createSharingBackend(),
) {
    val log = SecurityLog()

    var countries by mutableStateOf<List<CountryInfo>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var loadError by mutableStateOf<String?>(null); private set
    var scan by mutableStateOf<ScanSummary?>(null); private set
    var state by mutableStateOf<ConnState>(ConnState.Disconnected); private set

    private var target by mutableStateOf(settings.lastCountry)

    /** Código de país elegido; null = el mejor servidor de todos. Se recuerda entre sesiones. */
    var targetCountry: String?
        get() = target
        set(v) { target = v; settings.updateLastCountry(v) }

    // ---- compartir internet ----
    var sharing by mutableStateOf(false); private set
    var sharingError by mutableStateOf<String?>(null); private set
    var shareIfaces by mutableStateOf<List<SharingIface>>(emptyList()); private set
    val shareSelected = mutableStateListOf<String>()
    var shareEndpoints by mutableStateOf<List<String>>(emptyList()); private set
    var shareStats by mutableStateOf(SharingStats()); private set
    var tunnelUp by mutableStateOf(false); private set
    val recentBlocks = mutableStateListOf<BlockedEntry>()
    var shareTest by mutableStateOf<String?>(null); private set
    var shareTesting by mutableStateOf(false); private set

    // ---- verificación de salida y diagnóstico ----
    var leakWarning by mutableStateOf<String?>(null); private set
    var exitOk by mutableStateOf<String?>(null); private set
    var ipCheck by mutableStateOf<String?>(null); private set
    var ipChecking by mutableStateOf(false); private set
    var diagText by mutableStateOf(""); private set

    private var servers: List<VpnServer> = emptyList()
    private var job: Job? = null
    private var autoStopJob: Job? = null
    private var baselineIp: String? = null
    private var resumeSharingAfterConnect = false
    private var started = false
    private var lastDevices = -1
    private val http = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 15_000; connectTimeoutMillis = 10_000 } }

    val targetInfo: CountryInfo? get() = countries.firstOrNull { it.code == targetCountry }
    val busy: Boolean get() = state is ConnState.Searching || state is ConnState.Connecting

    init {
        engine.onLost = { scope.launch { handleLost() } }
    }

    /** Se llama una vez al abrir la app: recupera los servidores guardados, actualiza y, si lo pediste, conecta. */
    fun onAppStart() {
        if (started) return
        started = true
        scope.launch {
            loadCache()
            loadServers()
            if (settings.autoConnectOnStart && state is ConnState.Disconnected) connectBest()
        }
    }

    // ---------- lista de servidores ----------

    /** Actualizar a mano: también consulta las copias comunitarias de la lista. */
    fun refresh() {
        if (loading) return
        scope.launch { loadServers(includeMirrors = true) }
    }

    private suspend fun loadCache() {
        val text = withContext(Dispatchers.Default) { readTextFile(ServerCache.FILE) } ?: return
        val cached = withContext(Dispatchers.Default) { ServerCache.decode(text) }
        if (cached.isNotEmpty() && servers.isEmpty()) {
            servers = cached
            rank()
            log.add(Level.INFO, "Se cargaron ${cached.size} servidores guardados de la vez anterior.")
        }
    }

    private suspend fun loadServers(includeMirrors: Boolean = false, via: String? = null) {
        loading = true
        loadError = null
        try {
            val now = currentTimeMillis()
            val oldIds = servers.mapTo(HashSet()) { it.id }
            val official = try { client.fetchServers() } catch (e: Exception) { null }
            // Las copias comunitarias pesan varios MB: se consultan a mano o como mucho cada 6 horas
            val wantMirrors = via == null && settings.useMirrors &&
                (includeMirrors || now - settings.lastMirrorFetch > MIRROR_EVERY_MS)
            val mirrors: List<FetchResult> = if (wantMirrors) {
                coroutineScope {
                    ServerSources.MIRRORS
                        .map { url -> async { try { client.fetch(url, "espejo") } catch (e: Exception) { null } } }
                        .awaitAll()
                        .filterNotNull()
                }
            } else emptyList()
            if (official == null && mirrors.isEmpty()) throw IllegalStateException("sin fuentes")
            if (wantMirrors) settings.updateLastMirrorFetch(now)

            val results = listOfNotNull(official) + mirrors
            val all = results.flatMap { it.servers }.distinctBy { it.id } // si se repite, gana el oficial
            val reasons = HashMap<String, Int>()
            for (r in results) for ((k, v) in r.reasons) reasons[k] = (reasons[k] ?: 0) + v
            val rejected = results.sumOf { it.rejected }

            val merged = ServerCache.merge(all, servers, now)
            servers = merged
            rank()
            scan = ScanSummary(all.size, rejected, reasons, now)
            withContext(Dispatchers.Default) { writeTextFile(ServerCache.FILE, ServerCache.encode(merged)) }

            val fresh = all.count { it.id !in oldIds }
            if (via != null) {
                log.add(Level.OK, "Consultando desde $via: $fresh servidores nuevos. Ya hay ${merged.size} en ${countries.size} países.")
            } else {
                log.add(
                    Level.OK,
                    "Lista actualizada: ${official?.servers?.size ?: 0} oficiales y ${mirrors.sumOf { it.servers.size }} de espejos; " +
                        "$fresh nuevos. Ya hay ${merged.size} servidores en ${countries.size} países.",
                )
            }
            if (rejected > 0) {
                val danger = reasons.filterKeys { it.startsWith("directiva peligrosa") }.values.sum()
                if (danger > 0) log.add(Level.WARN, "Se bloquearon $danger servidores con perfiles que intentaban ejecutar comandos.")
                log.add(Level.INFO, "$rejected perfiles descartados por seguridad.")
            }
        } catch (e: Exception) {
            if (servers.isEmpty()) {
                loadError = "No se pudo descargar la lista de servidores. Revisa tu internet e inténtalo de nuevo."
            } else {
                log.add(Level.WARN, "No se pudo actualizar la lista; se usan los servidores guardados.")
            }
            log.add(Level.WARN, "Falló la descarga de servidores (${e::class.simpleName}).")
        } finally {
            loading = false
        }
    }

    private fun rank() {
        val ranked = ServerScorer.rank(servers, store, currentTimeMillis())
        countries = ServerScorer.groupByCountry(ranked)
    }

    // ---------- conexión ----------

    fun connectBest() {
        val country = targetCountry
        startConnect {
            if (servers.isEmpty()) loadServers()
            val chosen = countries.firstOrNull { it.code == country }
            // Si el país recordado ya no tiene servidores, se usa el mejor de todos
            chosen?.ranked ?: countries.flatMap { it.ranked }.sortedByDescending { it.score }
        }
    }

    fun connectServer(server: RankedServer) = startConnect { listOf(server) }

    private fun options() = EngineOptions(
        dns = if (settings.securityDns) settings.dnsUpstream.servers else emptyList(),
        killSwitch = settings.killSwitch,
        tapDriver = settings.tvBoxMode,
    )

    private fun startConnect(pick: suspend () -> List<RankedServer>) {
        if (state is ConnState.Connected || busy) return
        job = scope.launch {
            state = ConnState.Searching("Buscando el mejor servidor…")
            publishStatus()
            leakWarning = null
            exitOk = null
            // Tu IP de siempre, medida SIN VPN (se corta cualquier VPN previa), para comprobar después que cambió
            baselineIp = if (settings.leakCheck) {
                engine.disconnect()
                delay(600)
                fetchIp()
            } else null

            val pool = pick()
            if (pool.isEmpty()) {
                resumeSharingAfterConnect = false
                state = ConnState.Failed("No hay servidores disponibles ahora. Actualiza la lista e inténtalo otra vez.")
                publishStatus()
                return@launch
            }
            val candidates = pool.take(if (settings.autoFailover) 4 else 1)
            for ((i, c) in candidates.withIndex()) {
                val s = c.server
                state = ConnState.Connecting(s, i + 1, candidates.size)
                val r = engine.connect(s, options())
                diagText = engine.diagnostics()
                when (r) {
                    is EngineResult.Success -> {
                        if (settings.smartLearning) store.recordSuccess(s.id, r.connectMs, null)
                        usage.connected()
                        state = ConnState.Connected(s, currentTimeMillis())
                        tunnelUp = engine.isTunnelUp()
                        log.add(Level.OK, "Conectado a ${s.countryName} (${s.host}).")
                        publishStatus()
                        verifyExit()
                        if (settings.discoverOnConnect) {
                            // VPN Gate muestra una parte distinta de su lista según desde dónde se le pregunte
                            val via = s.countryName
                            scope.launch {
                                delay(8000)
                                if (state is ConnState.Connected && !loading) loadServers(via = via)
                            }
                        }
                        if (resumeSharingAfterConnect) {
                            resumeSharingAfterConnect = false
                            scope.launch { delay(3000); if (!sharing) startSharing() }
                        }
                        return@launch
                    }
                    is EngineResult.Failure -> {
                        if (settings.smartLearning) store.recordFailure(s.id)
                        usage.failed()
                        log.add(Level.WARN, "${s.host} no respondió (${r.reason}). Probando el siguiente.")
                    }
                    is EngineResult.Unavailable -> {
                        resumeSharingAfterConnect = false
                        state = ConnState.Failed(r.reason, r.needsInstall)
                        log.add(Level.WARN, "No se pudo iniciar la conexión: ${r.reason}")
                        publishStatus()
                        return@launch
                    }
                }
            }
            rank()
            resumeSharingAfterConnect = false
            state = ConnState.Failed("Ningún servidor respondió. Prueba con otro país o actualiza la lista. Hay más detalle en Seguridad.")
            publishStatus()
        }
    }

    fun disconnect() {
        job?.cancel()
        resumeSharingAfterConnect = false
        scope.launch {
            stopSharing()
            engine.disconnect()
            if (state is ConnState.Connected) log.add(Level.INFO, "Desconectado.")
            tunnelUp = false
            leakWarning = null
            exitOk = null
            state = ConnState.Disconnected
            publishStatus()
        }
    }

    /** La VPN terminó sola (servidor caído, el usuario la cerró desde otra app...). */
    private fun handleLost() {
        if (state !is ConnState.Connected) return
        val wasSharing = sharing
        stopSharing()
        tunnelUp = false
        exitOk = null
        if (settings.autoReconnect) {
            log.add(Level.WARN, "La VPN se cortó. Reconectando automáticamente…")
            resumeSharingAfterConnect = wasSharing
            state = ConnState.Disconnected
            connectBest()
        } else {
            log.add(Level.WARN, "La VPN se cortó. Se detuvo el compartir internet para no salir por tu red normal.")
            state = ConnState.Failed("La VPN se desconectó. Vuelve a conectar.")
            publishStatus()
        }
    }

    // ---------- notificación de estado (Android) ----------

    private fun publishStatus() {
        val s = state
        val info = when (s) {
            is ConnState.Connected -> StatusInfo(
                title = "Kuntur · ${s.server.countryName}",
                text = if (sharing) "VPN activa · compartiendo con ${shareStats.devices} dispositivo(s)" else "VPN activa",
                sharing = sharing,
                canShare = true,
            )
            is ConnState.Searching, is ConnState.Connecting ->
                StatusInfo("Kuntur", "Conectando…", sharing = false, canShare = false)
            else -> null
        }
        showStatus(info)
    }

    // ---------- perfiles para un router (TV Box y otros aparatos sin proxy) ----------

    /** Guarda en Descargas los mejores perfiles del país, listos para importar en un router con cliente OpenVPN. */
    fun exportForRouter(code: String, count: Int = 3): String {
        val info = countries.firstOrNull { it.code == code }
            ?: return "Todavía no hay servidores de ese país. Ve a Países y pulsa «Buscar más»."
        var saved = 0
        for ((i, r) in info.ranked.take(count).withIndex()) {
            val s = r.server
            val header = "# Kuntur · ${s.countryName} · servidor ${i + 1} (${s.ip})\n" +
                "# Si el router pide usuario y contraseña: vpn / vpn\n" +
                "# Los servidores gratuitos cambian cada pocas horas o días; si deja de conectar, exporta otros.\n"
            val name = "Kuntur-${s.countryCode}-${i + 1}-${s.ip}.ovpn"
            exportTextFile(name, header + ConfigBuilder.build(s.config, emptyList()))
                ?: return "No se pudo guardar el archivo. Revisa el permiso de almacenamiento."
            saved++
        }
        log.add(Level.OK, "Se guardaron $saved perfiles de ${info.name} para el router.")
        return "Listo: $saved perfiles de ${info.name} guardados en Descargas."
    }

    // ---------- verificación de salida ----------

    private suspend fun fetchIp(): String? = try {
        http.get("https://api.ipify.org").bodyAsText().trim().takeIf { Regex("^[0-9a-fA-F:.]{7,45}$").matches(it) }
    } catch (e: Exception) {
        null
    }

    /** Compara la IP de antes con la de ahora. Si no cambió, la VPN no está sacando tu tráfico. */
    private fun verifyExit() {
        val before = baselineIp ?: return
        if (!settings.leakCheck) return
        scope.launch {
            delay(2500)
            var now = fetchIp()
            if (now == before) { delay(3500); now = fetchIp() }
            if (state !is ConnState.Connected) return@launch
            when {
                now == null -> {
                    exitOk = "No se pudo verificar la salida (sin respuesta)."
                    log.add(Level.INFO, "No se pudo verificar la IP de salida.")
                }
                now == before -> {
                    leakWarning = "Tu IP pública no cambió: la VPN parece activa, pero tu tráfico sigue saliendo por tu operador."
                    exitOk = null
                    log.add(Level.WARN, "Posible fuga: la IP pública es la misma que sin VPN. Se detuvo el compartir.")
                    stopSharing()
                }
                else -> {
                    leakWarning = null
                    exitOk = "Salida verificada: tu IP pública ahora es $now, distinta a la real."
                    log.add(Level.OK, "Salida verificada: la IP pública cambió.")
                }
            }
        }
    }

    /** Pide tu IP pública a un servicio externo (solo si pulsas el botón). */
    fun checkPublicIp() {
        if (ipChecking) return
        scope.launch {
            ipChecking = true
            ipCheck = fetchIp() ?: "No se pudo comprobar. Revisa tu conexión."
            ipChecking = false
        }
    }

    // ---------- compartir internet ----------

    fun detectInterfaces() {
        val found = backend.interfaces()
        val keep = shareSelected.toSet()
        // Si Android no deja ver la zona Wi-Fi, se ofrece escuchar en todas las redes (con contraseña obligatoria)
        val list = if (found.none { it.hotspotLike }) {
            found + SharingIface("Todas las redes (menos seguro: exige contraseña)", ALL_NETWORKS, false)
        } else found
        shareIfaces = list
        shareSelected.clear()
        shareSelected.addAll(list.filter { it.hotspotLike || it.ip in keep }.map { it.ip })
    }

    fun toggleShareIface(ip: String) {
        if (ip in shareSelected) shareSelected.remove(ip) else shareSelected.add(ip)
    }

    fun toggleSharing() {
        if (sharing) {
            stopSharing()
        } else {
            if (shareSelected.isEmpty()) detectInterfaces()
            startSharing()
        }
    }

    private fun blockReason(host: String, ads: DomainMatcher): String? {
        if (DomainMatcher(settings.allowedHosts).isBlocked(host)) return null // el usuario lo permitió
        if (ads.isBlocked(host)) return "anuncios"
        if (settings.suspiciousDomains && DomainHeuristics.assess(host).score >= DomainHeuristics.BLOCK) return "sospechoso"
        return null
    }

    private fun shareFail(msg: String) {
        sharingError = msg
        log.add(Level.WARN, msg)
    }

    fun startSharing() {
        sharingError = null
        shareTest = null
        val st = state
        if (st !is ConnState.Connected || !engine.isTunnelUp()) {
            shareFail("Primero conecta la VPN. Sin VPN no se comparte nada: los dispositivos saldrían por la red de tu operador.")
            return
        }
        if (leakWarning != null) {
            shareFail("No se comparte: se detectó una posible fuga y tu IP no cambió con la VPN. Reconecta o prueba otro servidor.")
            return
        }
        if (shareSelected.isEmpty()) {
            shareFail("No hay ninguna red elegida. Activa la zona Wi-Fi del teléfono y pulsa Detectar.")
            return
        }
        val ads = DomainMatcher(settings.enabledDomains())
        val auth = settings.shareAuth || ALL_NETWORKS in shareSelected
        val err = backend.start(
            ips = shareSelected.toList(),
            port = settings.sharePort,
            user = if (auth) "kuntur" else null,
            pass = if (auth) settings.sharePassword else null,
            isBlocked = { blockReason(it, ads) != null },
            egressAllowed = { engine.isTunnelUp() },
            onBlocked = { host ->
                val why = blockReason(host, ads) ?: "bloqueado"
                scope.launch { addBlocked(host, why) }
            },
        )
        if (err != null) {
            shareFail(err)
            return
        }
        sharing = true
        shareStats = SharingStats()
        lastDevices = -1
        shareEndpoints = shareSelected.map { "$it:${settings.sharePort}" }
        log.add(Level.OK, "Compartiendo internet por ${st.server.countryName} en ${shareEndpoints.joinToString()}.")
        publishStatus()

        autoStopJob?.cancel()
        val mins = settings.shareTimeoutMin
        if (mins > 0) {
            autoStopJob = scope.launch {
                delay(mins * 60_000L)
                if (sharing) {
                    log.add(Level.INFO, "Se dejó de compartir solo, tras $mins minutos.")
                    stopSharing()
                }
            }
        }
    }

    fun stopSharing() {
        if (!sharing) return
        autoStopJob?.cancel()
        autoStopJob = null
        val s = backend.stats()
        usage.shared(s.bytesUp + s.bytesDown, s.blocked)
        backend.stop()
        sharing = false
        shareEndpoints = emptyList()
        log.add(Level.INFO, "Dejó de compartirse internet.")
        publishStatus()
    }

    /** Prueba el proxy desde este mismo teléfono, como lo haría otro dispositivo. */
    fun testShare() {
        if (!sharing || shareTesting) return
        val ip = shareSelected.firstOrNull() ?: return
        val all = ALL_NETWORKS in shareSelected
        val host = if (ip == ALL_NETWORKS) "127.0.0.1" else ip
        val auth = settings.shareAuth || all
        scope.launch {
            shareTesting = true
            shareTest = null
            shareTest = try {
                val out = withContext(Dispatchers.Default) {
                    backend.selfTest(host, settings.sharePort, if (auth) "kuntur" else null, if (auth) settings.sharePassword else null)
                }
                if (baselineIp != null && out == baselineIp) {
                    "El proxy responde, pero sale por tu IP real ($out), no por la VPN."
                } else {
                    "El proxy funciona. Sale a internet por la IP $out."
                }
            } catch (e: Exception) {
                "La prueba falló: ${e.message}"
            }
            shareTesting = false
        }
    }

    private fun addBlocked(host: String, reason: String) {
        val i = recentBlocks.indexOfFirst { it.host == host }
        if (i >= 0) {
            val e = recentBlocks.removeAt(i)
            recentBlocks.add(0, e.copy(count = e.count + 1))
        } else {
            recentBlocks.add(0, BlockedEntry(host, reason, 1))
            while (recentBlocks.size > 30) recentBlocks.removeAt(recentBlocks.lastIndex)
        }
    }

    /** El usuario decide que un sitio bloqueado en realidad está bien: se recuerda. */
    fun allowHost(host: String) {
        settings.addAllowed(host)
        recentBlocks.removeAll { it.host == host }
        log.add(Level.INFO, "Permitido: $host. Lo recordaré.")
    }

    /** La pantalla lo llama cada segundo mientras está abierta. */
    fun refreshShareStats() {
        tunnelUp = engine.isTunnelUp()
        if (sharing) {
            shareStats = backend.stats()
            if (!backend.isRunning()) {
                sharing = false
                shareEndpoints = emptyList()
                publishStatus()
            } else if (shareStats.devices != lastDevices) {
                lastDevices = shareStats.devices
                publishStatus()
            }
        }
    }

    companion object {
        const val ALL_NETWORKS = "0.0.0.0"
        private const val MIRROR_EVERY_MS = 6L * 60 * 60 * 1000
    }
}
