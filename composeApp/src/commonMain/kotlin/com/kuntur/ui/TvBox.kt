package com.kuntur.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuntur.core.AppController
import com.kuntur.core.ConnState
import com.kuntur.core.openHotspotSettings
import com.kuntur.core.openNetworkConnections
import com.kuntur.core.platformName
import com.kuntur.core.wifiHostingInfo

/** Para arrancar aparatos que piden una Wi-Fi con IP de otro país y no dejan poner un proxy (onn, TV Box, consolas). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvBoxScreen(c: AppController, onBack: () -> Unit) {
    val st = c.settings
    val windows = platformName() == "Windows"
    var wifiInfo by remember { mutableStateOf<String?>(null) }
    var code by remember {
        mutableStateOf(if (c.countries.any { it.code == "US" }) "US" else c.countries.firstOrNull()?.code ?: "US")
    }
    var result by remember { mutableStateOf<String?>(null) }
    val options = (listOf("US") + c.countries.sortedByDescending { it.ranked.size }.map { it.code })
        .distinct().filter { k -> c.countries.any { it.code == k } }.take(10)
    val info = c.countries.firstOrNull { it.code == code }
    val connected = c.state is ConnState.Connected

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TextButton(onClick = onBack) { Text("‹ Compartir") }
            Column {
                SectionTitle("Arrancar tu onn o TV Box")
                BodyMuted("Para aparatos que piden una Wi-Fi con IP de EE. UU. y no dejan poner un proxy.")
            }

            Panel {
                Text("Lo que conviene saber", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                BodyMuted("• El onn solo revisa tu ubicación durante la instalación inicial. Después ya no necesitas la VPN: son unos minutos.")
                Spacer(Modifier.height(4.dp))
                BodyMuted("• Walmart ya bloquea algunas VPN conocidas. Los servidores gratuitos de Kuntur son de voluntarios, con IPs que suelen ser de casas, y pueden pasar mejor, pero no está garantizado. Si uno falla, prueba otro.")
            }

            Panel {
                Text("Solo con el teléfono no se puede", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.Yellow)
                Spacer(Modifier.height(4.dp))
                BodyMuted("Android no deja que la Wi-Fi del teléfono salga por la VPN sin root, y el onn no admite proxy. Las apps que lo logran (como VPN Hotspot) exigen root y en Android 14 hay reportes de que fallan. Por eso la solución pasa por un PC o un router.")
            }

            // ---------------- Opción 1: PC ----------------
            Panel {
                Text("Opción 1 · PC con Windows (gratis, la recomendada)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                BodyMuted("Es lo que hace la función «Secure Hotspot» de Windscribe: el PC conecta a la VPN y reparte esa conexión por Wi-Fi o por cable.")
                Spacer(Modifier.height(10.dp))

                StepRow(1, connected, "Conecta Kuntur a Estados Unidos", if (connected) "Conectado" else "En Inicio, elige Estados Unidos y conecta")
                if (windows) {
                    ToggleRow(
                        "Modo TV Box",
                        "Usa el controlador TAP, el único que Windows deja elegir para compartir la VPN. Actívalo y vuelve a conectar. Si no conecta, apágalo.",
                        st.tvBoxMode, st::updateTvBoxMode,
                    )
                }
                StepRow(2, false, "Reparte la conexión", "Con Wi-Fi o con cable, como prefieras:")
                BodyMuted("Wi-Fi: Configuración → Red e Internet → Zona Wi-Fi móvil → en «Compartir mi conexión a Internet desde» elige el adaptador TAP u OpenVPN → activa la zona.")
                Spacer(Modifier.height(4.dp))
                BodyMuted("Cable (lo más fiable, si tu aparato tiene puerto de red): Conexiones de red → clic derecho en el adaptador de la VPN → Propiedades → Compartir → marca «Permitir que otros usuarios…» y elige la conexión del cable.")
                if (windows) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openHotspotSettings() }) { Text("Zona Wi-Fi móvil") }
                        OutlinedButton(onClick = { openNetworkConnections() }) { Text("Conexiones de red") }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { wifiInfo = wifiHostingInfo() }) { Text("Comprobar el Wi-Fi de este PC") }
                    wifiInfo?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Cyan) }
                }
                Spacer(Modifier.height(8.dp))
                StepRow(3, false, "Comprueba tu IP", "Antes de conectar el aparato, mira que sea de EE. UU.")
                OutlinedButton(onClick = { c.checkPublicIp() }, enabled = !c.ipChecking) {
                    Text(if (c.ipChecking) "Comprobando…" else "Comprobar mi IP pública")
                }
                c.ipCheck?.let { Text("IP pública del PC: $it", style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.height(8.dp))
                StepRow(4, false, "Conecta el aparato y haz la instalación", "Elige esa Wi-Fi (o el cable) en la pantalla de red del onn.")
                Spacer(Modifier.height(6.dp))
                BodyMuted("¿Y el internet del PC? Puede venir de tu Wi-Fi o cable de casa, o de tu celular por cable USB (Ajustes → Zona Wi-Fi → Anclaje USB).")
            }

            // ---------------- Opción 2: router ----------------
            Panel {
                Text("Opción 2 · Router con VPN", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                BodyMuted("Si no tienes PC con Wi-Fi compatible: un router con «cliente OpenVPN» (GL.iNet u OpenWrt) crea una Wi-Fi que ya sale por EE. UU. Sirve prestado o de un solo uso.")
                Spacer(Modifier.height(10.dp))
                Text("1. Elige el país y guarda los perfiles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { k ->
                        val name = c.countries.first { it.code == k }.name
                        FilterChip(selected = code == k, onClick = { code = k; result = null }, label = { Text(name) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                BodyMuted(
                    if (info != null) "${info.ranked.size} servidores de ${info.name}. Se guardan los 3 mejores."
                    else "Todavía no hay servidores. Ve a Países y pulsa «Buscar más»."
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { result = c.exportForRouter(code) }, enabled = info != null, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text("Guardar perfiles para el router", fontWeight = FontWeight.Bold)
                }
                result?.let { Text(it, color = if (it.startsWith("Listo")) Palette.Green else Palette.Yellow, style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(10.dp))
                Text("2. Impórtalos en el router", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                BodyMuted("En un GL.iNet: VPN → Cliente OpenVPN → Subir archivo → elige el .ovpn → Conectar. Si pide usuario y contraseña, escribe vpn y vpn.")
                Spacer(Modifier.height(6.dp))
                Text("3. Conecta el aparato a la Wi-Fi de ese router", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }

            Collapsible("Si nada de esto funciona") {
                BodyMuted("Prueba con otro servidor de Estados Unidos: no todos pasan la revisión del onn.")
                Spacer(Modifier.height(6.dp))
                BodyMuted("Una VPN de pago con servidores en casas («residenciales») o un servidor propio suele pasar mejor, y solo la necesitas unos minutos.")
                Spacer(Modifier.height(6.dp))
                BodyMuted("Pedirle a un amigo o familiar con PC que haga la instalación inicial también sirve: después el aparato queda listo.")
                Spacer(Modifier.height(6.dp))
                BodyMuted("No recomiendo rootear el teléfono: es riesgoso y falla en Android 14.")
            }
        }
    }
}
