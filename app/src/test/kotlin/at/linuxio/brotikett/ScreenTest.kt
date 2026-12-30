package at.linuxio.brotikett

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.brotikett.data.Settings
import at.linuxio.brotikett.data.Theme
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.print.Medias
import at.linuxio.brotikett.print.Models
import at.linuxio.brotikett.ui.Frame
import at.linuxio.brotikett.ui.Page
import at.linuxio.brotikett.ui.Shell
import at.linuxio.brotikett.ui.heightOf
import at.linuxio.brotikett.ui.starts
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The app as somebody uses it: by what can be read on the screen, and by touching it. */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app: App = ApplicationProvider.getApplicationContext()
    private val pictures = System.getProperty("screenshots").orEmpty()
    private lateinit var shell: Shell

    @Before fun start() {
        app.store.change { Settings(model = "PT-P710BT", media = "tze-12.0") }
    }

    private fun open(examples: Boolean, dark: Boolean = false) {
        if (examples) {
            val model = Models.byName("PT-P710BT")!!
            val media = Medias.byId(model, "tze-12.0")!!
            val height = heightOf(media, model)
            for (name in listOf("Address", "Numbered", "QR code", "Storage box")) {
                app.library.save(starts().first { it.name == name }.make(Label(name.replace(' ', '-'), media = media.id, heightMm = height)))
            }
        }
        app.store.change { it.copy(theme = if (dark) Theme.DARK else Theme.LIGHT) }
        shell = Shell(app)
        rule.setContent { Frame(shell) }
    }

    /** The picture of a label is drawn off the main thread. */
    private fun picture(name: String) {
        rule.waitForIdle()
        Thread.sleep(400)
        rule.waitForIdle()
        if (pictures.isNotEmpty()) captureScreenRoboImage("$pictures/$name.png")
    }

    private fun tap(text: String) = rule.onAllNodes(hasText(text) or hasContentDescription(text)).onFirst().performClick()

    private fun words(i: Int) = (shell.editing!!.label.elements[i] as Element.Text).text

    @Test fun nothingThereYet() {
        open(false)
        rule.onNodeWithText("No labels yet").assertIsDisplayed()
        picture("01-empty")
    }

    @Test fun aLabelIsMadeChangedAndPrinted() {
        open(false)
        tap("New label")
        picture("02-new")
        tap("Storage box")
        rule.onNodeWithText("Tap something on the label to change it, or add:").assertIsDisplayed()
        picture("03-editor")
        shell.editing!!.selected = 2
        picture("04-text")
        rule.onNode(hasSetTextAction() and hasContentDescription("Text")).performTextReplacement("Screws M3")
        rule.waitForIdle()
        assertEquals("Screws M3", words(1))
        tap("Undo")
        rule.waitForIdle()
        assertEquals("Cables", words(1))
        tap("Print")
        picture("05-print")
        tap("Print now")
        rule.onNodeWithText("Choose a printer first").assertExists()
        tap("Back")
        picture("06-list-one")
        assertEquals(1, app.library.list.value.size)
    }

    @Test fun anEmptyLabelIsNotKept() {
        open(false)
        tap("New label")
        rule.onNodeWithText("Empty").performScrollTo().performClick()
        rule.waitForIdle()
        tap("Back")
        rule.waitForIdle()
        assertEquals(0, app.library.list.value.size)
    }

    @Test fun thePages() {
        open(true)
        picture("10-list")
        tap("Printer")
        picture("11-printer")
        rule.onNodeWithText("Share the record").performScrollTo()
        picture("12-printer-below")
        shell.go(Page.Setup)
        picture("13-settings")
        shell.go(Page.About)
        picture("14-about")
        shell.go(Page.Licence(0))
        picture("15-licence")
    }

    @Test fun inTheDark() {
        open(true, dark = true)
        picture("20-list-dark")
        shell.open("Address")
        picture("21-editor-across-dark")
        shell.editing!!.selected = 1
        picture("22-selected-dark")
        shell.closeEditor()
        shell.nav.back()
        shell.open("QR-code")
        picture("23-qr-dark")
    }
}
