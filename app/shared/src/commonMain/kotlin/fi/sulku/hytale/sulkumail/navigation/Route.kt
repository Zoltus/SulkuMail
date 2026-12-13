package fi.sulku.hytale.sulkumail.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import fi.sulku.hytale.sulkumail.data.model.MailId
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey {
    @Serializable data object Settings : Route
    @Serializable data object ManageAccounts : Route
    @Serializable data object MailEditor : Route
    @Serializable data object MailsRoute : Route
    @Serializable data class MailRoute(val mailId: MailId) : Route
}

/** Opens [route], unless it's already the current screen, so repeated clicks don't stack copies. */
fun NavBackStack<NavKey>.navigateTo(route: Route) {
    if (lastOrNull() != route) add(route)
}
