package com.kuntur.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuntur.core.*
import kotlinx.coroutines.delay

private fun mb(bytes: Long) = fmt1(bytes / 1_048_576.0) + " MB"

private val DEVICES = listOf("Android", "iPhone", "Windows", "TV")
private val DEVICE_STEPS = listOf(
    "Ajustes → Wi-Fi → mantén pulsada la red → Modificar red → Opciones avanzadas → Proxy: Manual. Escribe la dirección y el puerto.",
    "Ajustes → Wi-Fi → toca la (i) junto a la red → Configurar proxy → Manual. Escribe el servidor y el puerto.",
    "Configuración → Red e Internet → Proxy → «Usar un servidor proxy». Escribe la dirección y el puerto.",
    "Busca «Proxy» en los ajustes de red de la TV. Si tu TV no tiene esa opción, no puede usar este método.",
)

@Composable
fun SharingScreen(c: AppController, goHome: () -> Unit, openTvBox: () -> Unit) {
    LaunchedEffect(Unit) {
        var tick = 0
        if (!c.sharing) c.detectInterfaces()
        while (true) {
            c.refreshShareStats()
            tick++
            // Mientras no aparezca la zona Wi-Fi, se busca sola cada 3 segundos
            if (!c.sharing && tick % 3 == 0 && c.shareIfaces.none { it.hotspotLike }) c.detectInterfaces()
            delay(1000)
        }
    }
    val state = c.state
    val country = (state as? ConnState.Connected)?.server?.countryName
    val connected = country != null
    val hotspot = c.shareIfaces.firstOrNull { it.hotspotLike }
    var device by remember { mutableStateOf(0) }
    var portText by remember { mutableStateOf(c.settings.sharePort.toString()) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                SectionTitle("Compartir internet")
                BodyMuted("Que tus otros dispositivos usen la VPN a través de la zona Wi-Fi de este equipo.")
            }

            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("¿Arrancar un onn o TV Box?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        BodyMuted("Para aparatos que piden IP de EE. UU. y no dejan poner proxy.")
                    }
                    OutlinedButton(onClick = openTvBox) { Text("Ver cómo") }
                }
            }

            c.leakWarning?.let { warn ->
                Panel {
                    Text("Posible fuga de IP", color = Palette.Red, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    BodyMuted(warn)
                }
            }

            if (!c.sharing) {
                // ---------- antes de compartir: tres pasos ----------
                Panel {
                    StepRow(
                        1, connected, "Conecta la VPN",
                        if (connected) "Conectado a $country" else "Ve a Inicio y pulsa Conectar",
                    ) { if (!connected) TextButton(onClick = goHome) { Text("Ir a Inicio") } }
                    StepRow(
                        2, c.shareSelected.isNotEmpty(), "Activa la zona Wi-Fi",
                        if (hotspot != null) "Detectada" else "Actívala en los ajustes del teléfono. Kuntur la busca sola.",
                    ) { if (c.shareSelected.isEmpty()) TextButton(onClick = { openHotspotSettings() }) { Text("Abrir ajustes") } }
                    StepRow(3, false, "Empieza a compartir", "Pulsa el botón de abajo")
                }
                Button(
                    onClick = { c.startSharing() },
                    enabled = connected && c.shareSelected.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Empezar a compartir", fontWeight = FontWeight.Bold) }
                c.sharingError?.let { Text(it, color = Palette.Red, style = MaterialTheme.typography.bodyMedium) }
            } else {
                // ---------- compartiendo ----------
                val devices = c.shareStats.devices
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (c.tunnelUp) Palette.Green else Palette.Red, size = 14)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                if (c.tunnelUp) "Compartiendo por ${country ?: "la VPN"}" else "VPN sin conexión",
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            )
                            BodyMuted(
                                if (!c.tunnelUp) "No sale nada hasta que vuelva la VPN."
                                else when (devices) {
                                    0 -> "Ningún dispositivo conectado todavía"
                                    1 -> "1 dispositivo conectado"
                                    else -> "$devices dispositivos conectados"
                                }
                            )
                        }
                    }
                }

                Panel {
                    Text("En el otro dispositivo, pon este proxy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    val ip = c.shareEndpoints.firstOrNull()?.substringBefore(':') ?: ""
                    if (ip == AppController.ALL_NETWORKS) {
                        BigValue("Dirección", "La IP de este teléfono en esa Wi-Fi (suele ser 192.168.43.1)")
                    } else {
                        BigValue("Dirección", ip)
                    }
                    BigValue("Puerto", c.settings.sharePort.toString())
                    if (c.settings.shareAuth || AppController.ALL_NETWORKS in c.shareSelected) {
                        BigValue("Usuario", "kuntur")
                        BigValue("Contraseña", c.settings.sharePassword)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DEVICES.forEachIndexed { i, name ->
                            FilterChip(selected = device == i, onClick = { device = i }, label = { Text(name) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    BodyMuted(DEVICE_STEPS[device])
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { c.testShare() }, enabled = !c.shareTesting, modifier = Modifier.weight(1f)) {
                        Text(if (c.shareTesting) "Probando…" else "Probar")
                    }
                    Button(
                        onClick = { c.stopSharing() },
                        colors = ButtonDefaults.buttonColors(containerColor = Palette.Red),
                        modifier = Modifier.weight(1f),
                    ) { Text("Dejar de compartir") }
                }
                c.shareTest?.let { r ->
                    Text(r, color = if (r.startsWith("El proxy funciona")) Palette.Green else Palette.Yellow, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Collapsible("¿Dice «sin Internet»?") {
                BodyMuted("Es normal hasta que ese dispositivo tenga puesto el proxy. Android no pasa el tráfico de la zona Wi-Fi por la VPN: solo lo hace este proxy. Con el proxy puesto, el aviso suele desaparecer.")
                Spacer(Modifier.height(6.dp))
                BodyMuted("Prueba rápida: en el otro dispositivo abre http://DIRECCIÓN:PUERTO en el navegador. Si ves «Kuntur está activo», la Wi-Fi llega al teléfono.")
                Spacer(Modifier.height(6.dp))
                BodyMuted("Funciona con navegadores y la mayoría de apps. Llamadas, juegos y algunas apps de video no pasan por un proxy.")
            }

            Collapsible("Opciones avanzadas", "Redes, puerto, contraseña y apagado automático") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Redes donde compartir", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { c.detectInterfaces() }, enabled = !c.sharing) { Text("Detectar") }
                }
                if (c.shareIfaces.isEmpty()) BodyMuted("No se detecta ninguna red. Activa la zona Wi-Fi y pulsa Detectar.")
                c.shareIfaces.forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.ip, style = MaterialTheme.typography.titleMedium)
                            BodyMuted(f.label + if (f.hotspotLike) " · zona compartida" else " · red normal")
                        }
                        Switch(checked = f.ip in c.shareSelected, onCheckedChange = { c.toggleShareIface(f.ip) }, enabled = !c.sharing)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = portText,
                    onValueChange = { t ->
                        portText = t.filter { it.isDigit() }.take(5)
                        portText.toIntOrNull()?.let { c.settings.updateSharePort(it) }
                    },
                    label = { Text("Puerto (1024–65535)") },
                    singleLine = true,
                    enabled = !c.sharing,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    "Pedir usuario y contraseña",
                    "Más seguro. Los ajustes de Wi-Fi de Android no la piden: el navegador sí; algunas apps no.",
                    c.settings.shareAuth, c.settings::updateShareAuth, enabled = !c.sharing,
                )
                Spacer(Modifier.height(4.dp))
                Text("Dejar de compartir solo después de", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Nunca", 30 to "30 min", 60 to "1 h", 120 to "2 h").forEach { (m, label) ->
                        FilterChip(
                            selected = c.settings.shareTimeoutMin == m,
                            onClick = { c.settings.updateShareTimeout(m) },
                            label = { Text(label) },
                            enabled = !c.sharing,
                        )
                    }
                }
                if (c.sharing) {
                    Spacer(Modifier.height(10.dp))
                    Text("Actividad", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    BodyMuted("${c.shareStats.total} conexiones · ${c.shareStats.blocked} bloqueadas")
                    BodyMuted("Bajada ${mb(c.shareStats.bytesDown)} · Subida ${mb(c.shareStats.bytesUp)}")
                    if (c.shareStats.refusedNoVpn > 0) {
                        Text("${c.shareStats.refusedNoVpn} intentos rechazados por no haber VPN.", color = Palette.Yellow, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (c.recentBlocks.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Bloqueados recientemente", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    BodyMuted("Si un sitio bueno quedó bloqueado, permítelo y Kuntur lo recordará.")
                    c.recentBlocks.take(8).forEach { b ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(b.host, style = MaterialTheme.typography.bodyMedium)
                                BodyMuted("${b.reason} · ${b.count} intentos")
                            }
                            OutlinedButton(onClick = { c.allowHost(b.host) }) { Text("Permitir") }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Comprobar por dónde sales", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                BodyMuted("Pide tu IP pública a api.ipify.org (servicio externo), solo si pulsas el botón.")
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { c.checkPublicIp() }, enabled = !c.ipChecking) {
                    Text(if (c.ipChecking) "Comprobando…" else "Comprobar mi IP pública")
                }
                c.ipCheck?.let { ip ->
                    Spacer(Modifier.height(6.dp))
                    Text("IP pública ahora: $ip", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
