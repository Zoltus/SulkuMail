package fi.sulku.sulkumail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.*
import fi.sulku.sulkumail.data.repositories.CustomFolderRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.navigation.Route
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import kotlin.uuid.Uuid

/** The combined folders, for the side drawer and the settings. */
@KoinViewModel
class CustomFoldersViewModel(repo: CustomFolderRepository) : ViewModel() {
    val folders: StateFlow<List<CustomFolder>> =
        repo.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** Makes a new combined folder, or edits one. Nothing is stored before [save]. */
@KoinViewModel
class CustomFolderEditorViewModel(
    @InjectedParam private val route: Route.CustomFolderEditor,
    private val repo: CustomFolderRepository,
    userRepo: UserRepository,
) : ViewModel() {

    val users: StateFlow<List<User>> =
        userRepo.observeUsers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isNew = route.id == null

    /** The folder as edited; null until loaded. Compose state, so the name field gets every key press at once. */
    var draft by mutableStateOf<CustomFolder?>(null)
        private set

    init {
        viewModelScope.launch {
            draft = route.id?.let { id -> repo.folders.first().find { it.id == id } } ?: CustomFolder(newId(), name = "")
        }
    }

    fun setName(name: String) = edit { it.copy(name = name) }

    /** Turning a folder on for every account replaces the single accounts' choices for it. */
    fun toggleEveryAccount(folder: Folder) = edit { draft ->
        if (folder in draft.everyAccount) draft.copy(everyAccount = draft.everyAccount - folder)
        else draft.copy(everyAccount = draft.everyAccount + folder, sources = draft.sources.filterNot { it.folder == folder }.toSet())
    }

    fun toggle(userId: UserId, folder: Folder) = edit { draft ->
        val source = FolderSource(userId, folder)
        draft.copy(sources = if (source in draft.sources) draft.sources - source else draft.sources + source)
    }

    fun save(onSaved: (id: String) -> Unit) {
        val folder = draft ?: return
        viewModelScope.launch {
            repo.save(folder.copy(name = folder.name.trim()))
            onSaved(folder.id)
        }
    }

    fun delete(onDeleted: (id: String) -> Unit) {
        val folder = draft ?: return
        viewModelScope.launch {
            repo.remove(folder.id)
            onDeleted(folder.id)
        }
    }

    private fun edit(change: (CustomFolder) -> CustomFolder) {
        draft = draft?.let(change)
    }

    private fun newId() = Uuid.random().toString()
}
