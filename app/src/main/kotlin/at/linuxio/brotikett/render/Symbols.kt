package at.linuxio.brotikett.render

import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import at.linuxio.brotikett.ui.Icons

/** The signs that can be put on a label: the line icons of the app. The names are saved in labels and never change. */
object Symbols {
    val all: Map<String, () -> ImageVector> = linkedMapOf(
        "home" to { Icons.Home }, "box" to { Icons.Box }, "folder" to { Icons.Folder }, "doc" to { Icons.Doc }, "bag" to { Icons.Bag },
        "call" to { Icons.Call }, "mail" to { Icons.Mail }, "place" to { Icons.Place }, "calendar" to { Icons.Calendar }, "clock" to { Icons.Clock },
        "alert" to { Icons.Alert }, "info" to { Icons.Info }, "ask" to { Icons.Ask }, "check" to { Icons.Check }, "close" to { Icons.Close },
        "up" to { Icons.ArrowUp }, "down" to { Icons.ArrowDown }, "left" to { Icons.ArrowLeft }, "right" to { Icons.ArrowRight },
        "lock" to { Icons.Lock }, "shield" to { Icons.Shield }, "bolt" to { Icons.Bolt }, "plug" to { Icons.Plug }, "network" to { Icons.Network },
        "wifi" to { Icons.Wifi }, "bluetooth" to { Icons.Bluetooth }, "usb" to { Icons.Usb }, "printer" to { Icons.Printer },
        "trash" to { Icons.Trash }, "recycle" to { Icons.Repeat }, "heart" to { Icons.Heart }, "star" to { Icons.Star },
        "cake" to { Icons.Cake }, "bowl" to { Icons.Bowl }, "droplet" to { Icons.Droplet }, "thermometer" to { Icons.Thermometer },
        "pill" to { Icons.Pill }, "syringe" to { Icons.Syringe }, "stethoscope" to { Icons.Stethoscope }, "scissors" to { Icons.Scissors },
        "paw" to { Icons.Paw }, "dog" to { Icons.Dog }, "cat" to { Icons.Cat }, "rabbit" to { Icons.Rabbit }, "bird" to { Icons.Bird },
        "fish" to { Icons.Fish }, "turtle" to { Icons.Turtle }, "bug" to { Icons.Bug }, "wallet" to { Icons.Wallet }, "bell" to { Icons.Bell },
    )

    /** The lines of a sign on a grid of 24, or nothing if the name is not known. */
    fun paths(name: String): List<android.graphics.Path> = all[name]?.invoke()?.root
        ?.filterIsInstance<VectorPath>()?.map { it.pathData.toPath().asAndroidPath() }.orEmpty()
}
