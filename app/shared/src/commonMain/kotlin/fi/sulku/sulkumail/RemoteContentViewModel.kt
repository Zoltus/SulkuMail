package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.RemoteContentRules
import fi.sulku.sulkumail.data.repositories.RemoteContentRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

/** Who may load content from the internet; used by the mail view and Settings. */
@KoinViewModel
class RemoteContentViewModel(private val repo: RemoteContentRepository) : ViewModel() {

    /** Null until loaded from storage. */
    val rules: StateFlow<RemoteContentRules?> =
        repo.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(change: (RemoteContentRules) -> RemoteContentRules) {
        viewModelScope.launch { repo.update(change) }
    }
}
