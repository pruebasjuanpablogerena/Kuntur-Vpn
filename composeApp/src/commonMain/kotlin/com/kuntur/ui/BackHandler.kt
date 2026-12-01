package com.kuntur.ui

import androidx.compose.runtime.Composable

/** Botón "Atrás" del sistema: en Android vuelve a la pantalla anterior en vez de cerrar la app. */
@Composable
expect fun BackHandlerCompat(enabled: Boolean, onBack: () -> Unit)
