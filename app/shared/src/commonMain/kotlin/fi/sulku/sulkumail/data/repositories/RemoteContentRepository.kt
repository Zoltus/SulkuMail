package fi.sulku.sulkumail.data.repositories

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.model.RemoteContentRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

@Single
class RemoteContentRepository(@Provided private val settings: KSafe) {
    private val lock = Mutex()

    val rules: Flow<RemoteContentRules> = settings.getFlow(KEY, RemoteContentRules())

    suspend fun update(change: (RemoteContentRules) -> RemoteContentRules) =
        settings.update(lock, KEY, RemoteContentRules(), change)

    private companion object {
        const val KEY = "remote_content"
    }
}
