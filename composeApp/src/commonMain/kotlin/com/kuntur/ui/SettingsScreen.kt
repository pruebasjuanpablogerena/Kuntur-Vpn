package com.kuntur.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuntur.core.AppController

/** page: 0 = ajustes, 1 = protección avanzada, 2 = seguridad y diagnóstico. */
@Composable
fun SettingsScreen(c: AppController, page: Int, setPage: (Int) -> Unit) {
    when (page) {
        1 -> SubPage(onBack = { setPage(0) }) { ProtectionAdvancedScreen(c) }
        2 -> SubPage(onBack = { setPage(0) }) { SecurityScreen(c) }
        else -> SettingsMain(c, setPage)
    }
}

@Composable
private fun SubPage(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) { Text("‹ Ajustes") }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Panel(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                BodyMuted(subtitle)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = Palette.Muted)
        }
    }
}

@Composable
private fun SettingsMain(c: AppController, setPage: (Int) -> Unit) {
    val st = c.settings
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("Ajustes")

            Panel {
                Text("Protección", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ToggleRow("Bloquear anuncios", "En los dispositivos que comparten tu internet.", st.blockAds, st::updateBlockAds)
                ToggleRow("DNS seguro", "Bloquea rastreadores y sitios peligrosos en toda la VPN.", st.securityDns, st::updateSecurityDns)
                ToggleRow(
                    "Comprobar que la VPN funciona",
                    "Al conectar verifica que tu IP cambió. Consulta api.ipify.org.",
                    st.leakCheck, st::updateLeakCheck,
                )
            }

            Panel {
                Text("Automático", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ToggleRow("Reconectar si se cae", "Vuelve a conectar y retoma el compartir internet.", st.autoReconnect, st::updateAutoReconnect)
                ToggleRow("Conectar al abrir Kuntur", "Usa el último país que elegiste.", st.autoConnectOnStart, st::updateAutoConnectOnStart)
            }

            Panel {
                Text("Servidores", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ToggleRow(
                    "Buscar en copias comunitarias",
                    "Aparecen más países. Descarga varios MB cada 6 horas.",
                    st.useMirrors, st::updateUseMirrors,
                )
                ToggleRow(
                    "Descubrir más al conectar",
                    "Al conectar, vuelve a buscar desde ese país para encontrar otros servidores.",
                    st.discoverOnConnect, st::updateDiscoverOnConnect,
                )
            }

            LinkRow("Protección avanzada", "Redes publicitarias, DNS, sitios sospechosos", onClick = { setPage(1) })
            LinkRow("Seguridad y diagnóstico", "Estado de las defensas, registro y resumen semanal", onClick = { setPage(2) })

            BodyMuted("Kuntur 0.9.0 · Los servidores gratuitos son de voluntarios: sirven para cambiar de país, no para datos sensibles.")
        }
    }
}
