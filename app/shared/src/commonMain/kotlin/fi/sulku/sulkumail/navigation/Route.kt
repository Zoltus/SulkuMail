package fi.sulku.sulkumail.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import fi.sulku.sulkumail.data.model.Folder
import fi.sulku.sulkumail.data.model.MailId
import fi.sulku.sulkumail.data.model.UserId
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey {
    @Serializable data object Settings : Route
    @Serializable data object ManageAccounts : Route
    @Serializable data object MailEditor : Route
    @Serializable data object Search : Route
    /** A screen with a mail list. */
    sealed interface MailList : Route
    /** The mail list of one account's [folder]. */
    @Serializable data class MailsRoute(val userId: UserId, val folder: Folder) : MailList
    /** The mail list of a custom folder, from several account folders. */
    @Serializable data class CustomFolderRoute(val id: String) : MailList
    /** Makes a new custom folder, or edits the one with [id]. */
    @Serializable data class CustomFolderEditor(val id: String? = null) : Route
    /** One mail, opened from [folder]; IDs are only unique within an account. */
    @Serializable data class MailRoute(val userId: UserId, val mailId: MailId, val folder: Folder) : Route
}

/** Opens [route], unless it's already the current screen, so repeated clicks don't stack copies. */
fun NavBackStack<NavKey>.navigateTo(route: Route) {
    if (lastOrNull() != route) add(route)
}
