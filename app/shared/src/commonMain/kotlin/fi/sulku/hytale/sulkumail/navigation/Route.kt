package fi.sulku.hytale.sulkumail.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey {
    @Serializable data object Settings : Route, NavKey
    @Serializable data object ManageAccounts : Route, NavKey
    @Serializable data object MailEditor : Route, NavKey
    @Serializable data object MailsRoute: Route, NavKey
    @Serializable
    data class MailRoute(val mailId: String) : Route, NavKey
}