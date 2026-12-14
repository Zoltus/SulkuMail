package fi.sulku.sulkumail.data.repositories

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.model.AiSettings
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

/** Stored encrypted, since the settings hold the API key. */
@Single
class AiSettingsRepository(@Provided private val settings: KSafe) {
    suspend fun get(): AiSettings = settings.get(KEY, AiSettings())

    suspend fun save(ai: AiSettings) = settings.put(KEY, ai)

    private companion object {
        const val KEY = "ai"
    }
}
