package fi.sulku.sulkumail.data.repositories

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.model.AiSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

/** Stored encrypted, since the settings hold the API key. */
@Single
class AiSettingsRepository(@Provided private val settings: KSafe) {
    val isEnabled: Flow<Boolean> = settings.getFlow(KEY, AiSettings()).map { it.isEnabled }

    suspend fun get(): AiSettings = settings.get(KEY, AiSettings())

    suspend fun save(ai: AiSettings) = settings.put(KEY, ai)

    private companion object {
        const val KEY = "ai"
    }
}
