package com.kuntur

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kuntur.resources.Res
import com.kuntur.resources.logo
import org.jetbrains.compose.resources.painterResource

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Kuntur",
        icon = painterResource(Res.drawable.logo),
        state = rememberWindowState(width = 1100.dp, height = 780.dp),
    ) {
        KunturApp()
    }
}
