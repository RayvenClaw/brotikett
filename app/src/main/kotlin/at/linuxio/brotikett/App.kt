package at.linuxio.brotikett

import android.app.Application
import at.linuxio.brotikett.data.Library
import at.linuxio.brotikett.data.Store
import at.linuxio.brotikett.link.Printer
import at.linuxio.brotikett.link.connect
import at.linuxio.brotikett.render.Renderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val store by lazy { Store(this) }
    val library by lazy { Library(filesDir) }
    val renderer by lazy { Renderer(library.pictures) }
    val printer by lazy { Printer({ connect(this, it) }) }
    /** For what has to go on when the screen is turned or left, above all printing. */
    val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}
