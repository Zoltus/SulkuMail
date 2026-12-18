package fi.sulku.sulkumail.data.repositories

import eu.anifantakis.lib.ksafe.KSafe
import fi.sulku.sulkumail.data.model.CustomFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

/** The user's own folders, in the order they were made. Kept out of the database so they survive its resets. */
@Single
class CustomFolderRepository(@Provided private val settings: KSafe) {
    private val lock = Mutex()

    val folders: Flow<List<CustomFolder>> = settings.getFlow(KEY, emptyList<CustomFolder>())

    /** Adds [folder], or replaces the one with its ID. */
    suspend fun save(folder: CustomFolder) = update { folders ->
        if (folders.none { it.id == folder.id }) folders + folder
        else folders.map { if (it.id == folder.id) folder else it }
    }

    suspend fun remove(id: String) = update { folders -> folders.filterNot { it.id == id } }

    private suspend fun update(change: (List<CustomFolder>) -> List<CustomFolder>) = lock.withLock {
        settings.put(KEY, change(settings.get(KEY, emptyList())))
    }

    private companion object {
        const val KEY = "custom_folders"
    }
}
