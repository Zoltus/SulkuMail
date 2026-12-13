package fi.sulku.hytale.sulkumail

import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import fi.sulku.hytale.sulkumail.navigation.Route
import fi.sulku.hytale.sulkumail.screens.manage_accounts.ManageAccounts
import fi.sulku.hytale.sulkumail.screens.settings.SettingsScreen
import fi.sulku.hytale.sulkumail.sidedrawer.SideDrawer
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.viewmodel.koinViewModel

@Preview
@Composable
fun App() {
    MaterialTheme {
        NavigationRoot()
    }
}

@Preview
@Composable
fun NavigationRoot(
    modifier: Modifier = Modifier,
    accountsViewModel: AccountsViewModel = koinViewModel(),
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Open)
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

    SideDrawer(
        backStack = backStack,
        drawerState = drawerState
    ) {
        NavDisplay(
            modifier = modifier,
            backStack = backStack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                // rememberViewModelStoreNavEntryDecorator(){ removeviewmodelstoreonpop = false/true, can be used globalviewmodel, def true } todo
            ),
            entryProvider = { key ->
                when (key) {
                    is Route.Settings -> NavEntry(key) { SettingsScreen(viewModel = accountsViewModel) }
                    is Route.ManageAccounts -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel) }
                    is Route.MailEditor -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel)/*MailEditorScreen()*/ }
                    is Route.MailsRoute -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel)/*MailsScreen()*/ }
                    is Route.MailRoute -> NavEntry(key) { ManageAccounts(viewModel = accountsViewModel)/*MailScreen() */ }
                    else -> error("Unknown route: $key")
                }
            }
        )
    }
}
