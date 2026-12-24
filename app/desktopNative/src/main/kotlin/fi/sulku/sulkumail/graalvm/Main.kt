package fi.sulku.sulkumail.graalvm

import java.io.File
import fi.sulku.sulkumail.main as startSulkuMail

/** Starts SulkuMail in the GraalVM build, after telling the libraries what they'd otherwise find out from Java or its arguments. */
fun main(args: Array<String>) {
    val app = File(ProcessHandle.current().info().command().get())
    System.setProperty("java.home", app.parent) // Compose looks for `bin/jawt.dll` there, and Java for `lib/fontconfig.bfc`.
    System.setProperty("sulkumail.webview2", File(app.parent, "webview2.dll").path)
    System.setProperty("skiko.renderApi", "SOFTWARE") // As in the Java build.
    System.setProperty("jpackage.app-path", app.path) // For starting with the computer.
    startSulkuMail(args)
}
