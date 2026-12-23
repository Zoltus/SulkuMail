package fi.sulku.sulkumail.data

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Uses its own part of the registry, so the computer's real startup programs aren't touched. */
class AutostartTest {
    private val isWindows = System.getProperty("os.name").startsWith("Windows")
    private val root = """Software\SulkuMailTest"""
    private val taskManager = """$root\Explorer\StartupApproved\Run"""
    private val autostart = WindowsAutostart("""C:\My Apps\SulkuMail.exe""", root)

    @AfterTest
    fun cleanUp() {
        if (!isWindows) return
        listOf("""$root\Run""", taskManager, """$root\Explorer\StartupApproved""", """$root\Explorer""", root)
            .filter { Advapi32Util.registryKeyExists(HKEY_CURRENT_USER, it) }
            .forEach { Advapi32Util.registryDeleteKey(HKEY_CURRENT_USER, it) }
    }

    @Test
    fun itCanBeTurnedOnAndOff() {
        if (!isWindows) return
        assertFalse(autostart.isOn)
        autostart.isOn = true
        assertTrue(autostart.isOn)
        assertEquals(
            """"C:\My Apps\SulkuMail.exe" --autostart""",
            Advapi32Util.registryGetStringValue(HKEY_CURRENT_USER, """$root\Run""", "SulkuMail"),
        )
        autostart.isOn = false
        assertFalse(autostart.isOn)
        autostart.isOn = false // Already off.
    }

    @Test
    fun turningItOffInTaskManagerCounts() {
        if (!isWindows) return
        fun setInTaskManager(state: Byte) =
            Advapi32Util.registrySetBinaryValue(HKEY_CURRENT_USER, taskManager, "SulkuMail", byteArrayOf(state, 0, 0, 0))
        autostart.isOn = true
        Advapi32Util.registryCreateKey(HKEY_CURRENT_USER, taskManager)
        setInTaskManager(3)
        assertFalse(autostart.isOn)
        setInTaskManager(2)
        assertTrue(autostart.isOn)
        setInTaskManager(3)
        autostart.isOn = true
        assertTrue(autostart.isOn)
    }

    @Test
    fun onLinuxItsAFileThatTheDesktopCanAlsoTurnOff() {
        val config = createTempDirectory("sulkumail-test-").toFile()
        val autostart = linuxAutostart("/opt/sulkumail/bin/SulkuMail", config)
        val file = File(config, "autostart/sulkumail.desktop")
        assertFalse(autostart.isOn)
        autostart.isOn = true
        assertTrue(autostart.isOn)
        assertTrue("Exec=\"/opt/sulkumail/bin/SulkuMail\" --autostart" in file.readLines())
        file.appendText("X-GNOME-Autostart-enabled=false\n")
        assertFalse(autostart.isOn)
        autostart.isOn = true
        assertTrue(autostart.isOn)
        autostart.isOn = false
        assertFalse(file.exists())
        config.deleteRecursively()
    }

    @Test
    fun onMacItsAValidFileWithTheAppsPath() {
        val home = createTempDirectory("sulkumail-test-").toFile()
        val path = "/Applications/Tom & Eve <3/SulkuMail.app/Contents/MacOS/SulkuMail"
        val autostart = macAutostart(path, home)
        autostart.isOn = true
        assertTrue(autostart.isOn)
        val xml = DocumentBuilderFactory.newInstance()
            .apply { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            .newDocumentBuilder().parse(File(home, "Library/LaunchAgents/fi.sulku.sulkumail.plist"))
        val strings = xml.getElementsByTagName("string").let { list -> List(list.length) { list.item(it).textContent } }
        assertEquals(listOf("fi.sulku.sulkumail", path, "--autostart"), strings)
        home.deleteRecursively()
    }
}
