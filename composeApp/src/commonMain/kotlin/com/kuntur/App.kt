package com.kuntur

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.kuntur.core.AppController
import com.kuntur.core.AppHolder
import com.kuntur.resources.Res
import com.kuntur.resources.splash_landscape
import com.kuntur.resources.splash_portrait
import com.kuntur.ui.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

private enum class Tab(val label: String, val icon: NavKind) {
    Home("Inicio", NavKind.Home),
    Countries("Países", NavKind.Globe),
    Sharing("Compartir", NavKind.Share),
    Settings("Ajustes", NavKind.Gear),
}

@Composable
fun KunturApp() {
    KunturTheme {
        val controller = remember { AppHolder.get() }
        LaunchedEffect(Unit) { controller.onAppStart() }

        var splash by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { delay(1600); splash = false }

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            MainScaffold(controller)
            AnimatedVisibility(visible = splash, enter = EnterTransition.None, exit = fadeOut(tween(500))) {
                Splash()
            }
        }
    }
}

@Composable
private fun Splash() {
    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Night)) {
        val portrait = maxHeight > maxWidth
        Image(
            painter = painterResource(if (portrait) Res.drawable.splash_portrait else Res.drawable.splash_landscape),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun MainScaffold(c: AppController) {
    var tab by remember { mutableStateOf(Tab.Home) }
    var openCountry by remember { mutableStateOf<String?>(null) }
    var settingsPage by remember { mutableStateOf(0) }
    var showTvBox by remember { mutableStateOf(false) }

    // "Atrás" vuelve a la pantalla anterior; solo en Inicio cierra la app (la VPN sigue activa)
    BackHandlerCompat(enabled = showTvBox || openCountry != null || settingsPage != 0 || tab != Tab.Home) {
        when {
            showTvBox -> showTvBox = false
            openCountry != null -> openCountry = null
            settingsPage != 0 -> settingsPage = 0
            else -> tab = Tab.Home
        }
    }

    val select: (Tab) -> Unit = { t ->
        tab = t
        if (t != Tab.Countries) openCountry = null
        if (t != Tab.Settings) settingsPage = 0
        if (t != Tab.Sharing) showTvBox = false
    }

    val content: @Composable () -> Unit = {
        when (tab) {
            Tab.Home -> HomeScreen(c, goCountries = { select(Tab.Countries) }, goShare = { select(Tab.Sharing) })
            Tab.Countries -> {
                val code = openCountry
                if (code == null) {
                    CountriesScreen(c, onOpen = { openCountry = it }, onFastest = { c.targetCountry = null })
                } else {
                    ServersScreen(c, code, onBack = { openCountry = null }, onConnected = { openCountry = null; tab = Tab.Home })
                }
            }
            Tab.Sharing ->
                if (showTvBox) TvBoxScreen(c) { showTvBox = false }
                else SharingScreen(c, goHome = { select(Tab.Home) }, openTvBox = { showTvBox = true })
            Tab.Settings -> SettingsScreen(c, settingsPage) { settingsPage = it }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 840.dp) {
            // PC, tablet y TV: barra lateral
            Row(Modifier.fillMaxSize()) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    Spacer(Modifier.weight(1f))
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { select(t) },
                            icon = { NavIcon(t.icon, if (tab == t) Palette.Cyan else Palette.Muted) },
                            label = { Text(t.label) },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = Palette.SurfaceHigh,
                                selectedTextColor = Palette.Cyan,
                                unselectedTextColor = Palette.Muted,
                            ),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { content() }
            }
        } else {
            // Celular: barra inferior
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { select(t) },
                                icon = { NavIcon(t.icon, if (tab == t) Palette.Cyan else Palette.Muted) },
                                label = { Text(t.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Palette.SurfaceHigh,
                                    selectedTextColor = Palette.Cyan,
                                    unselectedTextColor = Palette.Muted,
                                ),
                            )
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) { content() }
            }
        }
    }
}
