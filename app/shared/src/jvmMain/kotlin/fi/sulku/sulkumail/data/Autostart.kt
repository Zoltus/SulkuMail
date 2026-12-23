package fi.sulku.sulkumail.data

import com.sun.jna.platform.win32.Advapi32Util.registryCreateKey
import com.sun.jna.platform.win32.Advapi32Util.registryDeleteValue
import com.sun.jna.platform.win32.Advapi32Util.registryGetBinaryValue
import com.sun.jna.platform.win32.Advapi32Util.registryGetStringValue
import com.sun.jna.platform.win32.Advapi32Util.registrySetStringValue
import com.sun.jna.platform.win32.Advapi32Util.registryValueExists
import com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER

/** Windows starts the app with this, so it can start in the tray. */
const val AUTOSTART_ARGUMENT = "--autostart"

/**
 * Whether Windows starts the app when the user signs in. It's kept only in the registry, as the
 * user can also turn it off in Task Manager.
 */
class Autostart(appPath: String, root: String = """Software\Microsoft\Windows\CurrentVersion""") {
    private val command = "\"$appPath\" $AUTOSTART_ARGUMENT"
    private val run = """$root\Run"""
    private val taskManager = """$root\Explorer\StartupApproved\Run"""

    var isOn: Boolean
        get() = has(run) && registryGetStringValue(HKEY_CURRENT_USER, run, NAME) == command && !isOffInTaskManager()
        set(on) {
            registryCreateKey(HKEY_CURRENT_USER, run)
            if (on) registrySetStringValue(HKEY_CURRENT_USER, run, NAME, command) else delete(run)
            delete(taskManager)
        }

    /** Its first byte is odd for programs that are turned off. */
    private fun isOffInTaskManager() =
        has(taskManager) && registryGetBinaryValue(HKEY_CURRENT_USER, taskManager, NAME).firstOrNull()?.let { it % 2 != 0 } == true

    private fun has(key: String) = registryValueExists(HKEY_CURRENT_USER, key, NAME)

    private fun delete(key: String) { if (has(key)) registryDeleteValue(HKEY_CURRENT_USER, key, NAME) }

    companion object {
        private const val NAME = "SulkuMail"

        /** Null outside Windows, and when run from the IDE: then there's no SulkuMail.exe to start. */
        fun ofThisApp(): Autostart? =
            if (System.getProperty("os.name").startsWith("Windows")) System.getProperty("jpackage.app-path")?.let(::Autostart) else null
    }
}
