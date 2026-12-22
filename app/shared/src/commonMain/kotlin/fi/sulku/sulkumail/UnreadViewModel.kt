package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.UnreadCount
import fi.sulku.sulkumail.data.repositories.MailRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.koin.core.annotation.KoinViewModel

/** The unread counts in the side drawer. */
@KoinViewModel
class UnreadViewModel(mailRepo: MailRepository) : ViewModel() {
    val counts: StateFlow<List<UnreadCount>> =
        mailRepo.observeUnreadCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
