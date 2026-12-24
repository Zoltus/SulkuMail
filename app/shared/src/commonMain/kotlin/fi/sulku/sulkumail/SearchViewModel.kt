package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.searchTermsOf
import fi.sulku.sulkumail.data.repositories.CustomFolderRepository
import fi.sulku.sulkumail.data.repositories.MailRepository
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import fi.sulku.sulkumail.data.repositories.UserRepository
import fi.sulku.sulkumail.navigation.Route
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
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

/** What the user typed. [submits] counts the presses of Enter since the last change. */
data class SearchInput(val text: String = "", val submits: Int = 0)

/** The [mails] found for [terms], with those the mail services had found by then, [ids]. */
data class FoundMails(
    val terms: List<String> = emptyList(),
    val ids: Map<FolderSource, Set<MailId>> = emptyMap(),
    val mails: List<Mail> = emptyList(),
)

/** What's searched, and how the search on the mail services is going. */
data class ServerSearch(
    val terms: List<String> = emptyList(),
    val folders: List<ShownFolder> = emptyList(),
    val isRunning: Boolean = false,
    val ids: Map<FolderSource, Set<MailId>> = emptyMap(),
    /** By account; the others' mail is still shown. */
    val errors: Map<User, String> = emptyMap(),
)

/**
 * Searches the folders that the mail list of [route] shows. Cached mail shows while typing. After a pause, or Enter,
 * the mail services are asked too, and only the mail that isn't cached is downloaded.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@KoinViewModel
class SearchViewModel(
    @InjectedParam route: Route.MailList,
    private val mailRepo: MailRepository,
    userRepo: UserRepository,
    customFolders: CustomFolderRepository,
    private val mailSync: MailSyncRepository,
) : ViewModel() {
    private data class Query(val terms: List<String>, val folders: List<ShownFolder>, val submits: Int)

    val input: StateFlow<SearchInput>
        field = MutableStateFlow(SearchInput())

    val server: StateFlow<ServerSearch>
        field = MutableStateFlow(ServerSearch())

    private val query = combine(
        input.debounce { if (it.submits > 0 || it.text.isEmpty()) 0 else 200 },
        shownFolders(route, userRepo, customFolders),
    ) { input, folders -> Query(searchTermsOf(input.text), folders, input.submits) }.distinctUntilChanged()

    private val limit = MutableStateFlow(PAGE_SIZE)
    private val moreAsked = Channel<Unit>(Channel.CONFLATED)

    val found: StateFlow<FoundMails> = combine(
        server.map { Triple(it.terms, it.folders.map(ShownFolder::source), it.ids) }.distinctUntilChanged(),
        limit,
        ::Pair,
    ).flatMapLatest { (search, limit) ->
        val (terms, folders, ids) = search
        if (terms.isEmpty() || folders.isEmpty()) flowOf(FoundMails(terms, ids))
        else mailRepo.search(folders, terms, ids, limit).map { FoundMails(terms, ids, it) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FoundMails())

    init {
        viewModelScope.launch { query.collectLatest(::searchServers) }
    }

    fun setText(text: String) = input.update { if (it.text == text) it else it.copy(text = text, submits = 0) }

    /** Asks the mail services right away, and again if it failed. */
    fun submit() = input.update { it.copy(submits = it.submits + 1) }

    /** Finds older mail too, when the end of the list is reached. */
    fun loadMore() {
        limit.update { it + PAGE_SIZE }
        moreAsked.trySend(Unit)
    }

    /** Cancelled when the query changes. */
    private suspend fun searchServers(query: Query) {
        val canAsk = query.folders.isNotEmpty() && query.terms.sumOf { it.length } >= 2
        // Runs from the start, so "nothing found" doesn't show too early. Enter keeps what's already found.
        server.update { last ->
            val found = if (last.terms == query.terms && last.folders == query.folders) last.ids else emptyMap()
            ServerSearch(query.terms, query.folders, isRunning = canAsk, ids = found)
        }
        limit.value = PAGE_SIZE
        if (!canAsk) return
        if (query.submits == 0) delay(600)
        var pages: Map<ShownFolder, String?> = query.folders.associateWith { null }
        while (true) {
            pages = coroutineScope {
                pages.map { (folder, page) -> async { folder to searchServer(folder, query.terms, page) } }.awaitAll()
            }.mapNotNull { (folder, next) -> next?.let { folder to it } }.toMap()
            moreAsked.tryReceive() // From before these came.
            server.update { it.copy(isRunning = false) }
            if (pages.isEmpty()) return
            moreAsked.receive()
            server.update { it.copy(isRunning = true) }
        }
    }

    /** Returns the next page, or null if there's none or this one failed. */
    private suspend fun searchServer(folder: ShownFolder, terms: List<String>, page: String?): String? {
        var next: String? = null
        val error = errorMessageOf("Searching failed") {
            val result = mailSync.search(folder.user, folder.folder, terms, page)
            next = result.next
            server.update { it.copy(ids = it.ids + (folder.source to it.ids[folder.source].orEmpty() + result.ids)) }
        }
        if (error != null) server.update { it.copy(errors = it.errors + (folder.user to error)) }
        return next
    }

    private companion object {
        const val PAGE_SIZE = 200
    }
}
