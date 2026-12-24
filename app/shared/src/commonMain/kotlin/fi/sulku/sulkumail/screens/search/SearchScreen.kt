package fi.sulku.sulkumail.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.icons.FeatherIcons
import compose.icons.feathericons.Search
import compose.icons.feathericons.X
import fi.sulku.sulkumail.SearchViewModel
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.screens.mails.MailRow
import org.koin.compose.viewmodel.koinViewModel

/** Searches the mail of every account, or of a chosen one. */
@Composable
fun SearchScreen(onOpen: (Mail) -> Unit, viewModel: SearchViewModel = koinViewModel()) {
    val input by viewModel.input.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
    val server by viewModel.server.collectAsStateWithLifecycle()
    val changeError by viewModel.changeError.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    val accountOf = if (users.size > 1) users.associate { it.id to it.email } else emptyMap()
    var text by remember { mutableStateOf(input.text) } // Its own, as text that comes back late would undo fast typing.
    fun search(value: String) {
        text = value
        viewModel.setText(value)
    }
    val focus = remember { FocusRequester() }
    // Not when coming back from a mail: on a phone, the keyboard would cover the list.
    LaunchedEffect(Unit) { if (text.isEmpty()) focus.requestFocus() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 25.dp, top = 25.dp, end = 25.dp, bottom = 8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = ::search,
                placeholder = { Text("Search mail") },
                leadingIcon = { Icon(FeatherIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (text.isNotEmpty()) IconButton(onClick = { search(""); focus.requestFocus() }) {
                        Icon(FeatherIcons.X, contentDescription = "Clear")
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (users.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = input.account == null, onClick = { viewModel.setAccount(null) }, label = { Text("All accounts") })
                users.forEach { user ->
                    FilterChip(selected = input.account == user.id, onClick = { viewModel.setAccount(user.id) }, label = { Text(user.email) })
                }
            }
        }
        if (server.isRunning) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
        val errors = server.errors.map { (user, error) -> "${user.email}: not all mail was searched. $error" }
        (errors + listOfNotNull(changeError)).forEach {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 25.dp, vertical = 8.dp))
        }
        if (found.mails.isEmpty()) Text(
            when {
                found.terms.isEmpty() -> "Finds mail that has all the words. Put words in \"quotes\" to find them together."
                server.isRunning || server.ids.values.any { it.isNotEmpty() } -> "Searching…" // or the server's mail is about to show
                else -> "No mail found. Spam and trash aren't searched."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(25.dp),
        )
        key(found.terms) { // starts from the top when the search changes
            val listState = rememberLazyListState()
            // Otherwise newer mail that the server finds would stay hidden above the list.
            SideEffect {
                if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
            }
            LazyColumn(Modifier.fillMaxSize(), listState) {
                items(found.mails, key = { "${it.userId.value}/${it.id.value}" }) { mail ->
                    MailRow(mail, accountOf[mail.userId], onClick = { onOpen(mail) }, onStar = { viewModel.setStarred(mail, it) })
                    HorizontalDivider()
                }
                // At the end of the list. Again after each answer, as one may have only mail that's already listed.
                if (found.mails.isNotEmpty()) item(key = "more") {
                    LaunchedEffect(found.mails.size, server) { if (!server.isRunning) viewModel.loadMore() }
                }
            }
        }
    }
}
