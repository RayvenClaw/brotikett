package at.linuxio.brotikett

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import at.linuxio.brotikett.ui.Frame
import at.linuxio.brotikett.ui.Shell
import at.linuxio.brotikett.ui.receive

class Held(app: android.app.Application) : AndroidViewModel(app) {
    /** It lives as long as the screen does, turned or not. */
    val shell = Shell(app as App)
}

class MainActivity : ComponentActivity() {
    private val held: Held by viewModels()

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        if (state == null) take(intent)
        setContent { Frame(held.shell) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** What another app has handed over: a picture or some words for a new label. */
    private fun take(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        @Suppress("DEPRECATION")
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        held.shell.receive(intent.getStringExtra(Intent.EXTRA_TEXT), stream)
    }

    override fun onStop() {
        super.onStop()
        held.shell.keep()
    }
}
