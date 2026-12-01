package com.kuntur.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuntur.core.*
import com.kuntur.resources.Res
import com.kuntur.resources.logo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

private fun stateColor(s: ConnState): Color = when (s) {
    is ConnState.Connected -> Palette.Green
    is ConnState.Searching, is ConnState.Connecting -> Palette.Yellow
    is ConnState.Failed -> Palette.Red
    ConnState.Disconnected -> Palette.Neon
}

private fun headline(s: ConnState): String = when (s) {
    ConnState.Disconnected -> "Desconectado"
    is ConnState.Searching -> "Buscando servidor…"
    is ConnState.Connecting -> "Conectando a ${s.server.countryName}"
    is ConnState.Connected -> "Conectado"
    is ConnState.Failed -> "No se pudo conectar"
}

private fun detail(s: ConnState, c: AppController): String = when (s) {
    ConnState.Disconnected -> when {
        c.loading && c.countries.isEmpty() -> "Cargando servidores…"
        c.countries.isEmpty() -> "Todavía no hay servidores. Ve a Países y pulsa Actualizar."
        else -> "Toca el botón para conectar" + (c.targetInfo?.let { " a ${it.name}" } ?: " al mejor servidor") + "."
    }
    is ConnState.Searching -> s.message
    is ConnState.Connecting -> "Probando un servidor (${s.attempt} de ${s.total})…"
    is ConnState.Connected -> "Tu conexión sale por ${s.server.countryName}."
    is ConnState.Failed -> s.message
}

@Composable
fun ConnectButton(state: ConnState, onClick: () -> Unit) {
    val color = stateColor(state)
    val busy = state is ConnState.Searching || state is ConnState.Connecting
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "spinAngle",
    )
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    Box(
        modifier = Modifier
            .size(220.dp)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke
            drawCircle(color.copy(alpha = 0.10f))
            drawCircle(color.copy(alpha = 0.30f), radius = size.minDimension / 2 - inset, style = Stroke(stroke))
            if (busy) {
                drawArc(
                    color = color, startAngle = spin, sweepAngle = 100f, useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            } else {
                drawCircle(color, radius = size.minDimension / 2 - inset, style = Stroke(stroke * 0.5f))
            }
            if (focused) drawCircle(Palette.Yellow, radius = size.minDimension / 2 - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when (state) {
                    is ConnState.Connected -> "Desconectar"
                    is ConnState.Searching, is ConnState.Connecting -> "Cancelar"
                    else -> "Conectar"
                },
                fontSize = 24.sp, fontWeight = FontWeight.Bold, color = color,
            )
            if (state is ConnState.Connected) {
                Spacer(Modifier.height(6.dp))
                Text(countryFlag(state.server.countryCode) + " " + state.server.countryName, fontSize = 14.sp, color = Palette.Text)
            }
        }
    }
}

@Composable
fun HomeScreen(c: AppController, goCountries: () -> Unit, goShare: () -> Unit) {
    val state = c.state
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Res.drawable.logo), contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Kuntur", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    BodyMuted("Cruza fronteras")
                }
            }

            Spacer(Modifier.height(4.dp))
            ConnectButton(state) {
                when {
                    state is ConnState.Connected || c.busy -> c.disconnect()
                    else -> c.connectBest()
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(headline(state), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(detail(state, c), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }

            if (c.loading && c.countries.isEmpty()) CircularProgressIndicator()
            c.loadError?.let { err ->
                Panel {
                    Text(err, color = Palette.Red)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { c.refresh() }) { Text("Reintentar") }
                }
            }

            if (state is ConnState.Failed && state.needsEngine) {
                Button(onClick = { openEngineInstallPage() }) { Text("Instalar el componente de conexión") }
            }

            if (state is ConnState.Connected) {
                ConnectedPanel(c, state)

                // Resultado de la comprobación de que la VPN de verdad cambia tu IP
                c.leakWarning?.let { warn ->
                    Panel {
                        Text(warn, color = Palette.Red, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { c.disconnect() }) { Text("Desconectar") }
                    }
                }
                if (c.leakWarning == null) {
                    c.exitOk?.let { ok ->
                        Row(verticalAlignment = Alignment.Top) {
                            StatusDot(Palette.Green, size = 10)
                            Spacer(Modifier.width(8.dp))
                            BodyMuted(ok)
                        }
                    }
                }

                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Compartir internet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            BodyMuted(if (c.sharing) "Compartiendo ahora" else "Que tus otros dispositivos usen esta VPN")
                        }
                        OutlinedButton(onClick = goShare) { Text(if (c.sharing) "Ver" else "Abrir") }
                    }
                }
            } else if (!c.busy) {
                // Destino elegido
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val info = c.targetInfo
                        if (info != null) FlagBadge(info.code) else GlobeBadge()
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(info?.name ?: "Automático", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            BodyMuted(if (info != null) "${info.ranked.size} servidores" else "Elijo el mejor servidor por ti")
                        }
                        OutlinedButton(onClick = goCountries) { Text("Cambiar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedPanel(c: AppController, state: ConnState.Connected) {
    var now by remember { mutableStateOf(currentTimeMillis()) }
    LaunchedEffect(state.since) {
        while (true) { now = currentTimeMillis(); delay(1000) }
    }
    val score = c.countries.flatMap { it.ranked }.firstOrNull { it.server.id == state.server.id }?.score ?: 0.5
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatDuration(now - state.since), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                BodyMuted("Tiempo")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                QualityChip(score)
                Spacer(Modifier.height(4.dp))
                BodyMuted("Calidad")
            }
        }
    }
}

@Composable
fun EventRow(e: SecurityEvent) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        StatusDot(
            when (e.level) { Level.OK -> Palette.Green; Level.WARN -> Palette.Yellow; Level.INFO -> Palette.Cyan },
            size = 10,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.text, style = MaterialTheme.typography.bodyMedium)
            BodyMuted(formatClock(e.time))
        }
    }
}
