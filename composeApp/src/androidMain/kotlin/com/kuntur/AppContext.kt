package com.kuntur

import android.content.Context
import android.content.Intent

/** Contexto y utilidades de la actividad, accesibles desde el motor VPN. */
object AppContext {
    lateinit var app: Context

    /** Lanza una pantalla del sistema y avisa si el usuario aceptó (RESULT_OK). Lo asigna MainActivity. */
    var launcher: ((Intent, (Boolean) -> Unit) -> Unit)? = null
}
