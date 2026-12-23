package fi.sulku.sulkumail.data

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER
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
    private val autostart = Autostart("""C:\My Apps\SulkuMail.exe""", root)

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
}
