package org.willnat.crossposter

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.willnat.crossposter.app.App
import org.willnat.crossposter.core.storage.AndroidPlatform

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // "Teilen"-Menue anderer Apps: geteilter Text landet im Eingabefeld.
        val shared = intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)
        val manager = AndroidPlatform.accountManager(applicationContext)
        setContent { App(manager, initialText = shared.orEmpty()) }
    }
}
