package fi.sulku.sulkumail.screens.mails

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import compose.icons.FeatherIcons
import compose.icons.feathericons.Search
import compose.icons.feathericons.X
import fi.sulku.sulkumail.FoundMails
import fi.sulku.sulkumail.SearchViewModel
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.searchTermsOf

/**
 * A search field on top of the mail list called [title]. What it finds in the list's folders shows in place of [list],
 * until the text is cleared. Rows name their account from [accountOf]; [changeError] is from the last [onStar].
 */
@Composable
fun MailSearch(
    viewModel: SearchViewModel,
    title: String,
    accountOf: Map<UserId, String>,
    changeError: String?,
    onOpen: (Mail) -> Unit,
    onStar: (Mail, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    list: @Composable () -> Unit,
) {
    // Followed here, so that the next search doesn't begin with the last one's mail.
    val found by viewModel.found.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(viewModel.input.value.text) } // Its own, as text that comes back late would undo fast typing.
    fun search(value: String) {
        text = value
        viewModel.setText(value)
    }
    val focus = remember { FocusRequester() }
    val savedList = rememberSaveableStateHolder()
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = text.isNotEmpty(),
        onBackCompleted = { search("") },
    )

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = text,
            onValueChange = ::search,
            placeholder = { Text("Search $title", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(FeatherIcons.Search, contentDescription = null) },
            trailingIcon = {
                if (text.isNotEmpty()) IconButton(onClick = { search(""); focus.requestFocus() }) {
                    Icon(FeatherIcons.X, contentDescription = "Clear")
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.submit() }),
            modifier = Modifier.fillMaxWidth().padding(start = 25.dp, top = 12.dp, end = 25.dp).focusRequester(focus),
        )
        // Keeps the list's place while searching.
        if (text.isBlank()) savedList.SaveableStateProvider("list") { list() }
        else SearchResults(viewModel, text, found, accountOf, changeError, onOpen, onStar)
    }
}

@Composable
private fun SearchResults(
    viewModel: SearchViewModel,
    text: String,
    found: FoundMails,
    accountOf: Map<UserId, String>,
    changeError: String?,
    onOpen: (Mail) -> Unit,
    onStar: (Mail, Boolean) -> Unit,
) {
    val server by viewModel.server.collectAsStateWithLifecycle()
    Spacer(Modifier.height(8.dp))
    MailList(
        mails = found.mails,
        accountOf = accountOf,
        isLoading = server.isRunning,
        errors = server.errors.map { (user, error) -> "${user.email}: not all mail was searched. $error" } + listOfNotNull(changeError),
        emptyText = when {
            searchTermsOf(text).isEmpty() -> "Finds mail that has all the words. Put words in \"quotes\" to find them together."
            found.terms.isEmpty() || server.isRunning || found.ids != server.ids -> "Searching…"
            else -> "No mail found here."
        },
        shownFor = found.terms,
        onOpen = onOpen,
        onStar = onStar,
        onEnd = viewModel::loadMore,
    )
}
