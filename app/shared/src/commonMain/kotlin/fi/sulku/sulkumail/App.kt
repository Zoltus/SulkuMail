package fi.sulku.sulkumail

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import fi.sulku.sulkumail.data.repositories.BackgroundSync
import fi.sulku.sulkumail.navigation.OpenRequests
import fi.sulku.sulkumail.navigation.Route
import fi.sulku.sulkumail.navigation.navigateTo
import fi.sulku.sulkumail.navigation.open
import fi.sulku.sulkumail.screens.custom_folder.CustomFolderEditorScreen
import fi.sulku.sulkumail.screens.mail.MailScreen
import fi.sulku.sulkumail.screens.mail_editor.MailEditorScreen
import fi.sulku.sulkumail.screens.mails.MailsScreen
import fi.sulku.sulkumail.screens.manage_accounts.ManageAccounts
import fi.sulku.sulkumail.screens.settings.SettingsScreen
import fi.sulku.sulkumail.screens.start.StartScreen
import fi.sulku.sulkumail.sidedrawer.SideDrawer
import fi.sulku.sulkumail.theme.AppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Fetches new mail while the app is at least in the [fetchWhile] state; by default, while it's on the screen. */
@Preview
@Composable
fun App(fetchWhile: Lifecycle.State = Lifecycle.State.STARTED) {
    AppTheme {
        val start = koinViewModel<StartViewModel>()
        val backgroundSync = koinInject<BackgroundSync>()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // Not inside StartScreen: a window that starts hidden in the tray isn't redrawn, so it wouldn't get there.
        LaunchedEffect(lifecycle) {
            start.state.first { it == StartState.Open }
            lifecycle.repeatOnLifecycle(fetchWhile) { backgroundSync.run() }
        }
        StartScreen(start) { NavigationRoot() }
    }
}

@Preview
@Composable
fun NavigationRoot(
    modifier: Modifier = Modifier,
    accountsViewModel: AccountsViewModel = koinViewModel(),
    customFoldersViewModel: CustomFoldersViewModel = koinViewModel(),
    unreadViewModel: UnreadViewModel = koinViewModel(),
    mailEditorViewModel: MailEditorViewModel = koinViewModel(), // Here, so it keeps what's written when the editor is closed.
) {
    // Only used by the modal drawer on narrow windows; wide windows keep the drawer open.
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val backStack = rememberNavBackStack(
        configuration = SavedStateConfiguration {
            serializersModule = SerializersModule {
                polymorphic(NavKey::class) {
                    subclass(Route.MailEditor::class, Route.MailEditor.serializer())
                    subclass(Route.Settings::class, Route.Settings.serializer())
                    subclass(Route.ManageAccounts::class, Route.ManageAccounts.serializer())
                    subclass(Route.MailsRoute::class, Route.MailsRoute.serializer())
                    subclass(Route.MailRoute::class, Route.MailRoute.serializer())
                    subclass(Route.CustomFolderRoute::class, Route.CustomFolderRoute.serializer())
                    subclass(Route.CustomFolderEditor::class, Route.CustomFolderEditor.serializer())
                }
            }
        },
        // Default screen
        Route.Settings
    )

    val openRequests = koinInject<OpenRequests>()
    LaunchedEffect(backStack) {
        openRequests.handle { screens ->
            backStack.open(screens)
            launch { if (drawerState.isOpen) drawerState.close() }
        }
    }

    val users by accountsViewModel.users.collectAsState()
    val customFolders by customFoldersViewModel.folders.collectAsState()
    val unread by unreadViewModel.counts.collectAsState()

    LaunchedEffect(mailEditorViewModel) {
        for (event in mailEditorViewModel.events) when (event) {
            EditorEvent.CLOSE -> {
                backStack.removeAll { it == Route.MailEditor }
                if (backStack.isEmpty()) backStack.add(Route.Settings)
            }
            EditorEvent.SHOW -> backStack.navigateTo(Route.MailEditor)
        }
    }

    SideDrawer(
        backStack = backStack,
        drawerState = drawerState,
        users = users,
        customFolders = customFolders,
        unread = unread,
    ) {
        NavDisplay(
            modifier = modifier,
            backStack = backStack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                // ViewModels made inside an entry belong to it and are cleared when it's popped.
                rememberViewModelStoreNavEntryDecorator(),
                // A solid background: both screens are drawn for a few frames when switching.
                remember { NavEntryDecorator { entry -> Surface(Modifier.fillMaxSize()) { entry.Content() } } },
            ),
            transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            entryProvider = { key ->
                when (key) {
                    is Route.Settings -> NavEntry(key) {
                        SettingsScreen(
                            customFolders = customFolders,
                            onNewFolder = { backStack.navigateTo(Route.CustomFolderEditor()) },
                            onEditFolder = { backStack.navigateTo(Route.CustomFolderEditor(it.id)) },
                        )
                    }
                    is Route.ManageAccounts -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel) }
                    is Route.MailEditor -> NavEntry(key) { MailEditorScreen(users, mailEditorViewModel) }
                    is Route.MailList -> NavEntry(key) {
                        MailsScreen(
                            route = key,
                            onOpen = { backStack.navigateTo(Route.MailRoute(it.userId, it.id, it.folder)) },
                            onEdit = { backStack.navigateTo(Route.CustomFolderEditor(it.id)) },
                        )
                    }
                    is Route.CustomFolderEditor -> NavEntry(key) {
                        CustomFolderEditorScreen(
                            route = key,
                            // A new folder opens in place of the editor; editing goes back to where it was opened.
                            onSaved = { id ->
                                backStack.remove(key)
                                if (key.id == null) backStack.navigateTo(Route.CustomFolderRoute(id))
                            },
                            onDeleted = { id ->
                                backStack.removeAll { it == Route.CustomFolderRoute(id) || it == Route.CustomFolderEditor(id) }
                                if (backStack.isEmpty()) backStack.add(Route.Settings)
                            },
                            onCancel = { backStack.remove(key) },
                        )
                    }
                    is Route.MailRoute -> NavEntry(key) {
                        // Removes this screen only, so a second click (or a finished delete) can't close the list too.
                        MailScreen(route = key, onBack = { backStack.remove(key) })
                    }
                    else -> error("Unknown route: $key")
                }
            }
        )
    }
}
