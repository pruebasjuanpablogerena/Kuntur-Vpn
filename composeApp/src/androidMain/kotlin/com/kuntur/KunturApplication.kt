package com.kuntur

import android.app.Application

/** Se ejecuta antes que cualquier pantalla o servicio: así el contexto siempre está listo. */
class KunturApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.app = applicationContext
    }
}
