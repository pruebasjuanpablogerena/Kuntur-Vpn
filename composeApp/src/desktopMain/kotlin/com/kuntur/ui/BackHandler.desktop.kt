package com.kuntur.ui

import androidx.compose.runtime.Composable

@Composable
actual fun BackHandlerCompat(enabled: Boolean, onBack: () -> Unit) {
    // En escritorio no hay botón Atrás del sistema.
}
