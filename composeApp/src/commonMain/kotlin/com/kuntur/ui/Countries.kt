package com.kuntur.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kuntur.core.*

@Composable
fun CountriesScreen(c: AppController, onOpen: (String) -> Unit, onFastest: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(0) } // 0 A–Z, 1 mejores, 2 más servidores
    val favs = c.settings.favorites
    val q = query.trim()
    val list = c.countries
        .filter { it.name.contains(q, ignoreCase = true) || it.code.equals(q, ignoreCase = true) }
        .let { l ->
            when (sortMode) {
                1 -> l.sortedByDescending { it.best.score }
                2 -> l.sortedByDescending { it.ranked.size }
                else -> l
            }
        }
        .sortedByDescending { it.code in favs } // favoritos primero

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionTitle("Países")
                    BodyMuted("${c.countries.size} países · ${c.countries.sumOf { it.ranked.size }} servidores")
                }
                TextButton(onClick = { c.refresh() }, enabled = !c.loading) {
                    Text(if (c.loading) "Actualizando…" else "Buscar más")
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Buscar país") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = sortMode == 0, onClick = { sortMode = 0 }, label = { Text("A–Z") })
                FilterChip(selected = sortMode == 1, onClick = { sortMode = 1 }, label = { Text("Mejores") })
                FilterChip(selected = sortMode == 2, onClick = { sortMode = 2 }, label = { Text("Más opciones") })
            }
            Spacer(Modifier.height(10.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Panel(Modifier.clickable(onClick = onFastest)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlobeBadge()
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Automático", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                BodyMuted("Kuntur elige el mejor servidor por ti")
                            }
                            if (c.targetCountry == null) Text("Elegido", color = Palette.Green, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                items(list, key = { it.code }) { info ->
                    Panel(Modifier.clickable { onOpen(info.code) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FlagBadge(info.code)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(info.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                BodyMuted(if (info.ranked.size == 1) "1 servidor" else "${info.ranked.size} servidores")
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                QualityChip(info.best.score)
                                if (info.code in favs) Text("Favorito", color = Palette.Yellow, style = MaterialTheme.typography.labelMedium)
                                if (c.targetCountry == info.code) Text("Elegido", color = Palette.Green, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                if (list.isEmpty()) item {
                    BodyMuted(if (c.countries.isEmpty()) "Aún no hay países. Pulsa «Buscar más»." else "Ningún país coincide con la búsqueda.")
                }
            }
        }
    }
}

@Composable
fun ServersScreen(c: AppController, code: String, onBack: () -> Unit, onConnected: () -> Unit) {
    val info = c.countries.firstOrNull { it.code == code }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            TextButton(onClick = onBack) { Text("‹ Países") }
            if (info == null) { BodyMuted("Este país ya no está en la lista."); return@Column }

            Row(verticalAlignment = Alignment.CenterVertically) {
                FlagBadge(info.code, 56)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(info.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    BodyMuted(if (info.ranked.size == 1) "1 servidor disponible" else "${info.ranked.size} servidores disponibles")
                }
                QualityChip(info.best.score)
            }
            Spacer(Modifier.height(16.dp))

            Button(
                onClick = { c.targetCountry = info.code; c.connectBest(); onConnected() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Conectar a ${info.name}", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(8.dp))
            val isFav = info.code in c.settings.favorites
            OutlinedButton(onClick = { c.settings.toggleFavorite(info.code) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isFav) "Quitar de favoritos" else "Marcar como favorito")
            }
            Spacer(Modifier.height(16.dp))

            Collapsible(
                "Elegir un servidor",
                "Kuntur ya usa el mejor. Esto es solo si quieres escoger uno.",
            ) {
                info.ranked.take(20).forEachIndexed { i, r ->
                    val s = r.server
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Servidor ${i + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(8.dp))
                                QualityChip(r.score)
                            }
                            BodyMuted("${s.pingMs} ms · ${fmt1(s.speedMbps)} Mbps" + if (s.source == "espejo") " · copia comunitaria" else "")
                        }
                        OutlinedButton(onClick = { c.targetCountry = info.code; c.connectServer(r); onConnected() }) { Text("Usar") }
                    }
                }
                if (info.ranked.size > 20) BodyMuted("Hay ${info.ranked.size - 20} más; Kuntur los usa si los primeros fallan.")
            }
        }
    }
}
