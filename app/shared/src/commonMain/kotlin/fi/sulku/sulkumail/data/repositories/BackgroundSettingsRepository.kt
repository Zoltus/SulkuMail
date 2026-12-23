package fi.sulku.sulkumail.data.repositories

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.model.BackgroundSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

@Single
class BackgroundSettingsRepository(@Provided private val storage: KSafe) {
    private val lock = Mutex()

    val settings: Flow<BackgroundSettings> = storage.getFlow(KEY, BackgroundSettings())

    suspend fun update(change: (BackgroundSettings) -> BackgroundSettings) =
        storage.update(lock, KEY, BackgroundSettings(), change)

    private companion object {
        const val KEY = "desktop" // From when only the desktop app had these.
    }
}
