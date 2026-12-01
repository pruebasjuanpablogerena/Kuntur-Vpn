package com.kuntur

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.kuntur.core.AppHolder

class MainActivity : ComponentActivity() {

    private var pending: ((Boolean) -> Unit)? = null

    private val resultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        pending?.invoke(r.resultCode == Activity.RESULT_OK)
        pending = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContext.app = applicationContext
        AppContext.launcher = { intent, done ->
            pending = done
            resultLauncher.launch(intent)
        }
        // Android 13+: permiso para mostrar la notificación de estado
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent { KunturApp() }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** El botón del panel de ajustes rápidos abre la app pidiendo conectar. */
    private fun handle(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_CONNECT, false) == true) {
            intent.removeExtra(EXTRA_CONNECT)
            val c = AppHolder.get()
            c.onAppStart()
            c.connectBest()
        }
    }

    companion object {
        const val EXTRA_CONNECT = "connect"
    }
}
