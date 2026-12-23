package fi.sulku.sulkumail.data

import com.sun.jna.platform.win32.Advapi32Util.registryCreateKey
import com.sun.jna.platform.win32.Advapi32Util.registryDeleteValue
import com.sun.jna.platform.win32.Advapi32Util.registryGetBinaryValue
import com.sun.jna.platform.win32.Advapi32Util.registryGetStringValue
import com.sun.jna.platform.win32.Advapi32Util.registrySetStringValue
import com.sun.jna.platform.win32.Advapi32Util.registryValueExists
import com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER
import java.io.File

/** The computer starts the app with this, so it can start in the tray. */
const val AUTOSTART_ARGUMENT = "--autostart"

/** Whether the computer starts the app when the user signs in. Kept only where the system looks, so the two always agree. */
interface Autostart {
    var isOn: Boolean

    companion object {
        /** Null when run from the IDE: then there's no installed app to start. */
        fun ofThisApp(): Autostart? {
            val appPath = System.getProperty("jpackage.app-path") ?: return null
            val os = System.getProperty("os.name")
            val home = File(System.getProperty("user.home"))
            return when {
                os.startsWith("Windows") -> WindowsAutostart(appPath)
                os.startsWith("Mac") -> macAutostart(appPath, home)
                else -> linuxAutostart(appPath, System.getenv("XDG_CONFIG_HOME")?.let(::File) ?: File(home, ".config"))
            }
        }
    }
}

/** On while [file] is as SulkuMail made it. Linux desktops turn a program off by changing its file. */
internal class FileAutostart(private val file: File, private val content: String) : Autostart {
    override var isOn: Boolean
        get() = file.isFile && file.readText() == content
        set(on) {
            if (on) {
                file.parentFile.mkdirs()
                file.writeText(content)
            } else file.delete()
        }
}

internal fun linuxAutostart(appPath: String, config: File) = FileAutostart(
    File(config, "autostart/sulkumail.desktop"),
    """
    [Desktop Entry]
    Type=Application
    Name=SulkuMail
    Exec="$appPath" $AUTOSTART_ARGUMENT
    Terminal=false

    """.trimIndent(),
)

internal fun macAutostart(appPath: String, home: File) = FileAutostart(
    File(home, "Library/LaunchAgents/fi.sulku.sulkumail.plist"),
    """
    <?xml version="1.0" encoding="UTF-8"?>
    <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
    <plist version="1.0">
    <dict>
        <key>Label</key>
        <string>fi.sulku.sulkumail</string>
        <key>ProgramArguments</key>
        <array>
            <string>${appPath.replace("&", "&amp;").replace("<", "&lt;")}</string>
            <string>$AUTOSTART_ARGUMENT</string>
        </array>
        <key>RunAtLoad</key>
        <true/>
    </dict>
    </plist>

    """.trimIndent(),
)

/** In the registry. The user can also turn it off in Task Manager. */
internal class WindowsAutostart(appPath: String, root: String = """Software\Microsoft\Windows\CurrentVersion""") : Autostart {
    private val command = "\"$appPath\" $AUTOSTART_ARGUMENT"
    private val run = """$root\Run"""
    private val taskManager = """$root\Explorer\StartupApproved\Run"""

    override var isOn: Boolean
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

    private companion object {
        const val NAME = "SulkuMail"
    }
}
