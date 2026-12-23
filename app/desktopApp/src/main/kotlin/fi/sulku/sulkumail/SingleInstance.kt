package fi.sulku.sulkumail

import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import kotlin.concurrent.thread
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists

/**
 * False if SulkuMail is already running, maybe hidden in the tray: two would use the same mail database.
 * The running one is told, and gets [onOpenAgain]. They find each other through a socket file in the user's folder.
 */
internal fun isFirstInstance(onOpenAgain: () -> Unit): Boolean {
    val file = Path(System.getProperty("user.home"), ".sulkumail", "app.socket")
    val address = UnixDomainSocketAddress.of(file)
    if (runCatching { SocketChannel.open(address).close() }.isSuccess) return false
    // If this fails, the app still works, but can be started twice.
    runCatching {
        file.parent.createDirectories()
        file.deleteIfExists() // Left behind by the last run.
        val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(address)
        thread(isDaemon = true, name = "single instance") {
            while (true) {
                server.accept().close()
                onOpenAgain()
            }
        }
    }
    return true
}
