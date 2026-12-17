package fi.sulku.sulkumail

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import fi.sulku.sulkumail.navigation.Route
import fi.sulku.sulkumail.navigation.navigateTo
import fi.sulku.sulkumail.screens.mail.MailScreen
import fi.sulku.sulkumail.screens.mails.MailsScreen
import fi.sulku.sulkumail.screens.manage_accounts.ManageAccounts
import fi.sulku.sulkumail.screens.settings.SettingsScreen
import fi.sulku.sulkumail.sidedrawer.SideDrawer
import fi.sulku.sulkumail.theme.AppTheme
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.viewmodel.koinViewModel

@Preview
@Composable
fun App() {
    AppTheme {
        NavigationRoot()
    }
}

@Preview
@Composable
fun NavigationRoot(
    modifier: Modifier = Modifier,
    accountsViewModel: AccountsViewModel = koinViewModel(),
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
                }
            }
        },
        // Default screen
        Route.Settings
    )

    val users by accountsViewModel.users.collectAsState()

    SideDrawer(
        backStack = backStack,
        drawerState = drawerState,
        users = users,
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
                    is Route.Settings -> NavEntry(key) { SettingsScreen() }
                    is Route.ManageAccounts -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel) }
                    is Route.MailEditor -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel)/*MailEditorScreen()*/ }
                    is Route.MailsRoute -> NavEntry(key) {
                        MailsScreen(
                            user = users.find { it.id == key.userId },
                            route = key,
                            onOpen = { backStack.navigateTo(Route.MailRoute(it.userId, it.id)) },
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
