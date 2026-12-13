package fi.sulku.hytale.sulkumail.sidedrawer

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import compose.icons.FeatherIcons
import compose.icons.feathericons.Menu
import fi.sulku.hytale.sulkumail.navigation.Route
import fi.sulku.hytale.sulkumail.navigation.navigateTo
import kotlinx.coroutines.launch

/** Windows at least this wide keep the drawer open beside the content (Material's "expanded" width). */
private val PermanentDrawerMinWidth = 840.dp
private val DrawerWidth = 280.dp

/**
 * A drawer that stays open on wide windows (desktop, tablets) and slides over the content on
 * narrow ones (phones, narrow desktop windows), opened from a menu button.
 */
@Composable
fun SideDrawer(
    backStack: NavBackStack<NavKey>,
    drawerState: DrawerState,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.safeDrawingPadding()) {
        if (maxWidth >= PermanentDrawerMinWidth) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(
                        modifier = Modifier.width(DrawerWidth),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DrawerContent(onNavigate = backStack::navigateTo)
                    }
                },
                content = content,
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(DrawerWidth),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DrawerContent(onNavigate = { route ->
                            backStack.navigateTo(route)
                            scope.launch { drawerState.close() }
                        })
                    }
                },
            ) {
                Column {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(FeatherIcons.Menu, contentDescription = "Open menu")
                    }
                    content()
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.DrawerContent(onNavigate: (Route) -> Unit) {
    DrawerTop(onNavigate)
    DrawerMails()
    Spacer(Modifier.weight(1f)) // Pushes the bottom items to the bottom of the sheet.
    DrawerBottom(onNavigate)
}

@Composable
fun DrawerTop(onNavigate: (Route) -> Unit) {
    // Todo only show if logged in
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(text = "+ New Mail") },
        icon = {},
        selected = false,
        onClick = { onNavigate(Route.MailEditor) },
    )
}

@Composable
fun DrawerBottom(onNavigate: (Route) -> Unit) {
    HorizontalDivider()
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(text = "Manage Accounts") },
        // icon = { Icon(imageVector = mail.icon, contentDescription = mail.title) },
        selected = false,
        badge = { /*if (!mail.isSaved) Text(text = "*")*/ },
        onClick = { onNavigate(Route.ManageAccounts) },
    )
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(text = "Settings") },
        // icon = { Icon(imageVector = mail.icon, contentDescription = mail.title) },
        selected = false,
        badge = { /*if (!mail.isSaved) Text(text = "*")*/ },
        onClick = { onNavigate(Route.Settings) },
    )
}


@Preview
@Composable
fun ColumnScope.DrawerMails(/*nav: NavHostController*/) {
    Text("DrawerMails")

    /*
    val userVm = koinInject<AccountsViewModel>()
    val drwVm = koinViewModel<DrawerViewModel>()

    val users by userVm.users.collectAsState(initial = emptyList())
    val selectedFolder by drwVm.selectedUserFolder.collectAsState()
    val expandedUsers by drwVm.expandedUsers.collectAsState()

    LazyColumn(modifier = Modifier.weight(1f)) {
        items(users) { user ->
            val userInfo = user.userInfo
            val isExpanded = expandedUsers.contains(user)
            NavigationDrawerItem(
                selected = false,
                shape = MaterialTheme.shapes.small,
                label = {
                    Column {
                        Text(text = userInfo.name)
                        Text(
                            text = userInfo.email,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                icon = {
                    Icon(
                        painter = painterResource(Res.drawable.google), contentDescription = "MailIcon",
                        modifier = Modifier.size(18.dp),
                    )
                },
                badge = {
                    val arrow = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown
                    Icon(arrow, contentDescription = "Expand folder arrow")
                },
                onClick = {
                    userVm.selectUser(user)
                    nav.navigate(MailsRoute)
                    drwVm.toggleUserExpansion(user)
                },
            )
            AnimatedVisibility(visible = isExpanded) {
                Column {
                    Folder.entries.forEach { folder ->
                        val isSelected = user to folder == selectedFolder
                        NavigationDrawerItem(
                            shape = MaterialTheme.shapes.small,
                            label = { Text(text = folder.label) },
                            icon = {
                                Spacer(Modifier.width(20.dp))
                                Icon(imageVector = folder.icon, contentDescription = folder.contentDesc)
                            },
                            selected = isSelected,
                            badge = { *//*Unread amount?*//* },
                            onClick = {
                                userVm.selectUser(user)
                                drwVm.selectFolder(user, folder)
                            },
                        )
                    }
                }
            }
        }
    }*/
}


