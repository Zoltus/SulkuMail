package fi.sulku.hytale.sulkumail.sidedrawer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.width
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import fi.sulku.hytale.sulkumail.getPlatform
import fi.sulku.hytale.sulkumail.navigation.Route

@Composable
fun SideDrawer(
    backStack: NavBackStack<NavKey>,
    drawerState: DrawerState,
    content: @Composable () -> Unit
) {
    // Show sidebar only if current route has LoginRoute
    val drawerConent = @Composable {
        DrawerContent(drawerState, backStack)
    }
    // Desktop has different sidebar
    if (getPlatform().name.contains("Java")) {
        PermanentNavigationDrawer(content = content, drawerContent = drawerConent)
    } else {
        ModalNavigationDrawer(content = content, drawerContent = drawerConent)
    }
}


@Composable
private fun DrawerContent(
    drawerState: DrawerState,
    backStack: NavBackStack<NavKey>,
) {
    AnimatedVisibility(
        visible = drawerState.isOpen,
        enter = expandHorizontally(animationSpec = tween(durationMillis = 200)),
        exit = shrinkHorizontally(animationSpec = tween(durationMillis = 200))
    ) {
        PermanentDrawerSheet(
            modifier = Modifier.width(280.dp),
        ) {
            DrawerTop(backStack)
            DrawerMails()

            // Bottom nav
            Column(verticalArrangement = Arrangement.Bottom) {
                DrawerBottom(backStack)
            }
        }
    }
}

@Composable
fun DrawerTop(backStack: NavBackStack<NavKey>) {
    // Todo only show if logged in
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(text = "+ New Mail") },
        icon = {},
        selected = false,
        onClick = { backStack.add(Route.MailEditor) },
    )
}

@Composable
fun DrawerBottom(backStack: NavBackStack<NavKey>) {
    HorizontalDivider()
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(text = "Manage Accounts") },
        // icon = { Icon(imageVector = mail.icon, contentDescription = mail.title) },
        selected = false,
        badge = { /*if (!mail.isSaved) Text(text = "*")*/ },
        onClick = { backStack.add(Route.ManageAccounts) },
    )
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(text = "Settings") },
        // icon = { Icon(imageVector = mail.icon, contentDescription = mail.title) },
        selected = false,
        badge = { /*if (!mail.isSaved) Text(text = "*")*/ },
        onClick = { backStack.add(Route.Settings) },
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


