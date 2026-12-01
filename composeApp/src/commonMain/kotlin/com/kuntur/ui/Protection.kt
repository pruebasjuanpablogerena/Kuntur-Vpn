package com.kuntur.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuntur.core.AppController
import com.kuntur.core.dns.Blocklists
import com.kuntur.core.dns.DnsUpstream

/** Opciones para quien quiere afinar. Los valores por defecto ya funcionan bien. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProtectionAdvancedScreen(c: AppController) {
    val st = c.settings
    var showGroups by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                SectionTitle("Protección avanzada")
                BodyMuted("Opciones para afinar. Los valores por defecto ya funcionan bien.")
            }

            Panel {
                Text("Redes publicitarias", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                BodyMuted("Cuáles se bloquean en los dispositivos que comparten tu internet.")
                TextButton(onClick = { showGroups = !showGroups }) { Text(if (showGroups) "Ocultar lista" else "Elegir redes") }
                if (showGroups) {
                    Blocklists.GROUPS.forEach { g ->
                        ToggleRow(g.title, "${g.domains.size} dominios", st.groupOn(g.id), { st.setGroup(g.id, it) }, enabled = st.blockAds)
                    }
                }
            }

            Panel {
                Text("DNS de seguridad", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                BodyMuted("Quién traduce las direcciones web dentro de la VPN. Algunos bloquean sitios peligrosos.")
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DnsUpstream.entries.forEach { d ->
                        FilterChip(selected = st.dnsUpstream == d, onClick = { st.updateDns(d) }, label = { Text(d.title) }, enabled = st.securityDns)
                    }
                }
                Spacer(Modifier.height(4.dp))
                BodyMuted(st.dnsUpstream.desc)
            }

            Panel {
                ToggleRow(
                    "Bloquear sitios sospechosos al compartir",
                    "Bloquea dominios con varias señales de riesgo a la vez. Si bloquea uno bueno, permítelo desde Compartir.",
                    st.suspiciousDomains, st::updateSuspicious,
                )
                ToggleRow(
                    "Bloquear DNS fuera de la VPN",
                    "Windows: evita fugas de DNS. En Android el bloqueo total se activa en los ajustes del sistema (ver Seguridad y diagnóstico).",
                    st.killSwitch, st::updateKillSwitch,
                )
                ToggleRow("Cambiar de servidor si uno falla", "Prueba el siguiente del mismo país.", st.autoFailover, st::updateAutoFailover)
                ToggleRow("Recordar qué servidores te funcionan", "Los pone primero. Todo queda en tu dispositivo.", st.smartLearning, st::updateSmartLearning)
            }
        }
    }
}
