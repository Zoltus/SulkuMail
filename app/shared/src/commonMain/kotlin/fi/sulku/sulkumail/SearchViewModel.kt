package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.searchTermsOf
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

/** What the user typed and chose. [account] null: all of them. [submits] counts the presses of Enter since the last change. */
data class SearchInput(val text: String = "", val account: UserId? = null, val submits: Int = 0)

/** The [mails] found for [terms]. */
data class FoundMails(val terms: List<String> = emptyList(), val mails: List<Mail> = emptyList())

/** What's searched, and how the search on the mail services is going. */
data class ServerSearch(
    val terms: List<String> = emptyList(),
    val users: List<User> = emptyList(),
    val isRunning: Boolean = false,
    val hasMore: Boolean = false,
    val ids: Map<UserId, Set<MailId>> = emptyMap(),
    /** By account; the others' mail is still shown. */
    val errors: Map<User, String> = emptyMap(),
)

/**
 * Finds mail in every account. Cached mail shows while typing. After a pause, or Enter, the mail services are asked
 * too, and only the mail that isn't cached is downloaded.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@KoinViewModel
class SearchViewModel(
    private val mailRepo: MailRepository,
    userRepo: UserRepository,
    private val mailSync: MailSyncRepository,
) : ViewModel() {
    private data class Query(val terms: List<String>, val users: List<User>, val submits: Int)

    val users: StateFlow<List<User>> = userRepo.observeUsers().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val input: StateFlow<SearchInput>
        field = MutableStateFlow(SearchInput())

    val server: StateFlow<ServerSearch>
        field = MutableStateFlow(ServerSearch())

    /** The error of the last failed star click; cleared by the next one. */
    val changeError: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    private val query = combine(input.debounce { if (it.submits > 0) 0 else 200 }, users) { input, users ->
        Query(searchTermsOf(input.text), users.filter { input.account == null || it.id == input.account }, input.submits)
    }.distinctUntilChanged()

    private val limit = MutableStateFlow(PAGE_SIZE)
    private val moreAsked = Channel<Unit>(Channel.CONFLATED)

    val found: StateFlow<FoundMails> = combine(
        server.map { Triple(it.terms, it.users.map(User::id), it.ids) }.distinctUntilChanged(),
        limit,
        ::Pair,
    ).flatMapLatest { (search, limit) ->
        val (terms, users, ids) = search
        if (terms.isEmpty()) flowOf(FoundMails()) else mailRepo.search(users, terms, ids, limit).map { FoundMails(terms, it) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FoundMails())

    init {
        viewModelScope.launch {
            mailRepo.clearFound()
            query.collectLatest(::searchServers)
        }
    }

    fun setText(text: String) = input.update { if (it.text == text) it else it.copy(text = text, submits = 0) }

    fun setAccount(account: UserId?) = input.update { it.copy(account = account, submits = 0) }

    /** Asks the mail services right away, and again if it failed. */
    fun submit() = input.update { it.copy(submits = it.submits + 1) }

    /** Finds older mail too, when the end of the list is reached. */
    fun loadMore() {
        limit.update { it + PAGE_SIZE }
        moreAsked.trySend(Unit)
    }

    fun setStarred(mail: Mail, isStarred: Boolean) {
        val user = users.value.find { it.id == mail.userId } ?: return
        viewModelScope.launch {
            changeError.value = null
            changeError.value = errorMessageOf("Starring the mail failed") { mailSync.setStarred(user, mail.id, isStarred) }
        }
    }

    /** Cancelled when the query changes. */
    private suspend fun searchServers(query: Query) {
        val canAsk = query.users.isNotEmpty() && query.terms.sumOf { it.length } >= 2
        // Runs from the start, so "nothing found" doesn't show too early. Enter keeps what's already found.
        server.update { last ->
            val found = if (last.terms == query.terms && last.users == query.users) last.ids else emptyMap()
            ServerSearch(query.terms, query.users, isRunning = canAsk, ids = found)
        }
        limit.value = PAGE_SIZE
        if (!canAsk) return
        if (query.submits == 0) delay(600)
        var pages: Map<User, String?> = query.users.associateWith { null }
        while (true) {
            pages = coroutineScope {
                pages.map { (user, page) -> async { user to searchServer(user, query.terms, page) } }.awaitAll()
            }.mapNotNull { (user, next) -> next?.let { user to it } }.toMap()
            moreAsked.tryReceive() // From before these came.
            server.update { it.copy(isRunning = false, hasMore = pages.isNotEmpty()) }
            if (pages.isEmpty()) return
            moreAsked.receive()
            server.update { it.copy(isRunning = true) }
        }
    }

    /** Returns the next page, or null if there's none or this one failed. */
    private suspend fun searchServer(user: User, terms: List<String>, page: String?): String? {
        var next: String? = null
        val error = errorMessageOf("Searching failed") {
            val result = mailSync.search(user, terms, page)
            next = result.next
            server.update { it.copy(ids = it.ids + (user.id to it.ids[user.id].orEmpty() + result.ids)) }
        }
        if (error != null) server.update { it.copy(errors = it.errors + (user to error)) }
        return next
    }

    private companion object {
        const val PAGE_SIZE = 200
    }
}
