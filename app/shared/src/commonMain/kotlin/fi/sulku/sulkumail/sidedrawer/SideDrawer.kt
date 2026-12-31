package fi.sulku.sulkumail.sidedrawer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import compose.icons.FeatherIcons
import compose.icons.feathericons.AlertOctagon
import compose.icons.feathericons.ChevronDown
import compose.icons.feathericons.ChevronUp
import compose.icons.feathericons.Edit
import compose.icons.feathericons.Edit2
import compose.icons.feathericons.FileText
import compose.icons.feathericons.Inbox
import compose.icons.feathericons.Layers
import compose.icons.feathericons.Menu
import compose.icons.feathericons.Search
import compose.icons.feathericons.Send
import compose.icons.feathericons.Settings
import compose.icons.feathericons.Trash2
import compose.icons.feathericons.Users
import fi.sulku.sulkumail.components.CoverWebView
import fi.sulku.sulkumail.components.RightClickMenu
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.CustomFolder
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.FolderSource
import fi.sulku.sulkumail.data.model.UnreadCount
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.countIn
import fi.sulku.sulkumail.data.model.label
import fi.sulku.sulkumail.navigation.Route
import fi.sulku.sulkumail.navigation.navigateTo
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import sulkumail2026.app.shared.generated.resources.Res
import sulkumail2026.app.shared.generated.resources.google
import sulkumail2026.app.shared.generated.resources.microsoft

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
    users: List<User>,
    customFolders: List<CustomFolder>,
    unread: List<UnreadCount>,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val current = backStack.lastOrNull()
    BoxWithConstraints(Modifier.safeDrawingPadding()) {
        if (maxWidth >= PermanentDrawerMinWidth) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(
                        modifier = Modifier.width(DrawerWidth),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DrawerContent(users, customFolders, unread, current, onNavigate = backStack::navigateTo)
                    }
                },
                content = content,
            )
        } else {
            if (drawerState.isOpen || drawerState.isAnimationRunning) CoverWebView()
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(DrawerWidth),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DrawerContent(users, customFolders, unread, current, onNavigate = { route ->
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

/** New mail on top, combined folders and the accounts with their folders in the middle, navigation at the bottom. */
@Composable
private fun ColumnScope.DrawerContent(
    users: List<User>,
    customFolders: List<CustomFolder>,
    unread: List<UnreadCount>,
    current: NavKey?,
    onNavigate: (Route) -> Unit,
) {
    DrawerItem("New mail", FeatherIcons.Edit, selected = current == Route.MailEditor) {
        onNavigate(Route.MailEditor)
    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp))

    // Takes the free space, so the bottom items stay at the bottom; scrolls when there are many accounts.
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        if (users.isEmpty()) {
            Text(
                "No accounts yet",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
            )
        }
        customFolders.forEach { folder ->
            key(folder.id) {
                val route = Route.CustomFolderRoute(folder.id)
                val count = unread.countIn(folder.sourcesIn(users))
                RightClickMenu(items = { close ->
                    DropdownMenuItem(
                        text = { Text("Edit folder") },
                        leadingIcon = { Icon(FeatherIcons.Edit2, contentDescription = null, Modifier.size(18.dp)) },
                        onClick = { close(); onNavigate(Route.CustomFolderEditor(folder.id)) },
                    )
                }) {
                    DrawerItem(folder.name, FeatherIcons.Layers, selected = current == route, count) { onNavigate(route) }
                }
            }
        }
        if (customFolders.isNotEmpty() && users.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        val openFolder = current as? Route.MailsRoute
        users.forEach { user ->
            key(user.id) {
                AccountItem(
                    user = user,
                    unread = unread.countIn(listOf(FolderSource(user.id, Folder.INBOX))),
                    openFolder = openFolder?.takeIf { it.userId == user.id }?.folder,
                    onOpenFolder = { folder -> onNavigate(Route.MailsRoute(user.id, folder)) },
                )
            }
        }
    }

    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    DrawerItem("Manage accounts", FeatherIcons.Users, selected = current == Route.ManageAccounts) {
        onNavigate(Route.ManageAccounts)
    }
    DrawerItem("Settings", FeatherIcons.Settings, selected = current == Route.Settings) {
        onNavigate(Route.Settings)
    }
}

/**
 * An account row that opens and closes its folder list. [unread] is the inbox's count, and [openFolder]
 * this account's folder on screen, if any.
 */
@Composable
private fun AccountItem(user: User, unread: Int, openFolder: Folder?, onOpenFolder: (Folder) -> Unit) {
    // Starts open when one of its folders is on screen; afterwards only the chevron row toggles it.
    var expanded by rememberSaveable { mutableStateOf(openFolder != null) }

    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        icon = {
            Image(
                painter = painterResource(user.provider.logo),
                contentDescription = user.provider.label,
                modifier = Modifier.size(20.dp),
            )
        },
        label = {
            Column {
                Text(user.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    user.email,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        badge = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!expanded) UnreadBadge(unread) // otherwise it's at the inbox
                Icon(
                    if (expanded) FeatherIcons.ChevronUp else FeatherIcons.ChevronDown,
                    contentDescription = if (expanded) "Hide folders" else "Show folders",
                )
            }
        },
        selected = false,
        onClick = { expanded = !expanded },
    )
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column(Modifier.padding(start = 12.dp)) {
            Folder.real.forEach { folder ->
                val count = if (folder == Folder.INBOX) unread else 0
                DrawerItem(folder.label(user.provider), folder.icon, selected = folder == openFolder, count) {
                    onOpenFolder(
                        folder
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerItem(label: String, icon: ImageVector, selected: Boolean, unread: Int = 0, onClick: () -> Unit) {
    NavigationDrawerItem(
        shape = MaterialTheme.shapes.small,
        label = { Text(label) },
        icon = { Icon(icon, contentDescription = null) },
        badge = { UnreadBadge(unread) },
        selected = selected,
        onClick = onClick,
    )
}

/** Nothing when all is read. */
@Composable
private fun UnreadBadge(count: Int) {
    if (count == 0) return
    Text(
        if (count > 999) "999+" else count.toString(),
        fontWeight = FontWeight.Bold,
        modifier = Modifier.semantics { contentDescription = "$count unread" },
    )
}

/** Full-color brand logo, so it's drawn with [Image] instead of a tinted [Icon]. */
private val MailProvider.logo: DrawableResource
    get() = when (this) {
        MailProvider.GOOGLE -> Res.drawable.google
        MailProvider.OUTLOOK -> Res.drawable.microsoft
    }

private val Folder.icon: ImageVector
    get() = when (this) {
        Folder.INBOX -> FeatherIcons.Inbox
        Folder.SENT -> FeatherIcons.Send
        Folder.DRAFTS -> FeatherIcons.FileText
        Folder.SPAM -> FeatherIcons.AlertOctagon
        Folder.TRASH -> FeatherIcons.Trash2
        Folder.FOUND, Folder.FOUND_SPAM, Folder.FOUND_TRASH -> FeatherIcons.Search
    }
