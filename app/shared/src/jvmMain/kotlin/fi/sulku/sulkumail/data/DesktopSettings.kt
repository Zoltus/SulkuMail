package fi.sulku.sulkumail.data

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.repositories.update
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

@Serializable
data class DesktopSettings(
    val notify: Boolean = true,
    /** Closing the window leaves the app in the tray, fetching mail. */
    val keepRunning: Boolean = false,
) {
    /** The tray icon also shows the notifications. */
    val hasTrayIcon: Boolean get() = notify || keepRunning
}

@Single
class DesktopSettingsRepository(@Provided private val storage: KSafe) {
    private val lock = Mutex()

    val settings: Flow<DesktopSettings> = storage.getFlow(KEY, DesktopSettings())

    suspend fun update(change: (DesktopSettings) -> DesktopSettings) = storage.update(lock, KEY, DesktopSettings(), change)

    private companion object {
        const val KEY = "desktop"
    }
}
