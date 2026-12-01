package com.kuntur.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuntur.core.AppController
import com.kuntur.core.openKillSwitchSettings
import com.kuntur.core.platformName
import com.kuntur.core.dns.Blocklists
import com.kuntur.core.dns.DomainHeuristics
import com.kuntur.core.dns.DomainMatcher

@Composable
private fun Check(done: Boolean, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        StatusDot(if (done) Palette.Green else Palette.Yellow, size = 12)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            BodyMuted(detail)
        }
    }
}

@Composable
private fun DomainTester(c: AppController) {
    var text by remember { mutableStateOf("") }
    val domain = text.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':').trimEnd('.')

    Panel {
        Text("Probador de dominios", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        BodyMuted("Escribe una dirección y mira cómo la ve Kuntur. Todo se analiza en tu equipo.")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            label = { Text("Ejemplo: ads.unity3d.com") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        if (domain.contains('.')) {
            val blocked = DomainMatcher(Blocklists.GROUPS.flatMap { it.domains }.toSet()).isBlocked(domain)
            val inActive = DomainMatcher(c.settings.enabledDomains()).isBlocked(domain)
            val verdict = DomainHeuristics.assess(domain)
            Spacer(Modifier.height(10.dp))
            when {
                inActive -> VerdictRow(Palette.Red, "Se bloquearía", "Está en tu lista de anuncios activa.")
                blocked -> VerdictRow(Palette.Yellow, "Está en una lista desactivada", "Actívala en Ajustes → Protección avanzada para bloquearla.")
                verdict.suspicious -> VerdictRow(Palette.Yellow, "Parece sospechoso", verdict.reasons.joinToString(", ") + ". Puntuación ${fmt1(verdict.score * 100)} de 100.")
                else -> VerdictRow(Palette.Green, "Parece normal", "No está en las listas y su nombre no tiene señales de riesgo. Esto no garantiza que sea seguro.")
            }
        }
    }
}

@Composable
private fun VerdictRow(color: Color, title: String, detail: String) {
    Row(verticalAlignment = Alignment.Top) {
        StatusDot(color, size = 12)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            BodyMuted(detail)
        }
    }
}

@Composable
fun SecurityScreen(c: AppController) {
    val scan = c.scan
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle("Seguridad y diagnóstico")
            BodyMuted("Los servidores gratuitos los ponen voluntarios desconocidos. Por eso la app no confía en ellos: revisa cada perfil antes de usarlo.")

            Panel {
                Check(true, "Lista de servidores por HTTPS", "La descarga va cifrada; no se acepta HTTP.")
                Check(
                    true, "Perfiles revisados",
                    if (scan != null) "${scan.accepted} aceptados · ${scan.rejected} rechazados en el último análisis."
                    else "Se revisan al descargar la lista.",
                )
                Check(true, "Scripts bloqueados", "Un perfil que intente ejecutar comandos en tu equipo se rechaza completo.")
                Check(true, "Sin cifrado, no se conecta", "Se rechaza cualquier servidor que pida cifrado nulo.")
                Check(true, "Sin telemetría de Kuntur", "Lo que aprende la app se queda en tu dispositivo. La verificación de salida consulta api.ipify.org solo si la dejas activada.")
                Check(
                    c.settings.leakCheck, "Verificación de salida",
                    if (c.settings.leakCheck) "Al conectar compara tu IP antes y después; si no cambia, avisa y no comparte."
                    else "Desactivada en Ajustes.",
                )
                Check(true, "Programa de VPN comprobado",
                    if (platformName() == "Android") "Se recuerda la firma de «OpenVPN para Android»; si cambia, no se conecta."
                    else "Antes de ejecutarlo como administrador se comprueba la firma digital de openvpn.exe.")
                Check(true, "Sitios sospechosos al compartir", "Se bloquean dominios con varias señales de riesgo; tú decides qué permitir.")
                Check(true, "Compartir solo con VPN", "El proxy se niega a conectar si no hay VPN activa y se detiene si se corta.")
                Check(true, "Tu red local protegida", "Quien use tu proxy no puede llegar a tu red local, al teléfono ni a servicios internos.")
                Check(true, "DNS de seguridad en el túnel", "Al conectar, la VPN usa el DNS filtrado que elegiste en Ajustes.")
                Check(
                    false, "Kill switch (bloqueo total sin VPN)",
                    if (platformName() == "Android")
                        "Actívalo en Ajustes de Android → VPN → OpenVPN para Android → «Bloquear conexiones sin VPN»."
                    else
                        "Windows bloquea el DNS fuera de la VPN. El bloqueo de todo el tráfico no está implementado.",
                )
                if (platformName() == "Android") {
                    OutlinedButton(onClick = { openKillSwitchSettings() }) { Text("Abrir ajustes de VPN") }
                }
                Check(false, "Prueba de fuga de DNS", "Pendiente: hoy se comprueba la IP, no las consultas DNS una por una.")
            }

            if (scan != null && scan.reasons.isNotEmpty()) {
                Panel {
                    Text("Por qué se rechazaron perfiles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    scan.reasons.entries.sortedByDescending { it.value }.forEach { (why, n) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(why, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("$n", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }

            val w = c.usage.week()
            Panel {
                Text("Resumen de los últimos 7 días", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                BodyMuted("${w.connects} conexiones · ${w.failures} servidores que fallaron")
                BodyMuted("${fmt1(w.sharedBytes / 1_048_576.0)} MB compartidos · ${w.blocked} sitios bloqueados al compartir")
                BodyMuted(if (w.failures > w.connects && w.failures > 3) "Fallan muchos servidores: prueba otro país o actualiza la lista." else "Los servidores que te funcionan suben solos en el ranking.")
            }

            Panel {
                Text("Detalle técnico de la última conexión", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                BodyMuted("Si algo falla, mantén pulsado para copiar este texto y envíalo para poder ayudarte. No incluye tus contraseñas.")
                Spacer(Modifier.height(6.dp))
                if (c.diagText.isBlank()) {
                    BodyMuted("Todavía no hay datos.")
                } else {
                    SelectionContainer {
                        Text(c.diagText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            DomainTester(c)

            Panel {
                Text("Registro de actividad", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                if (c.log.events.isEmpty()) BodyMuted("Todavía no hay actividad.")
                c.log.events.take(30).forEach { EventRow(it) }
            }
        }
    }
}
