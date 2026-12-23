package fi.sulku.sulkumail.data.model

import fi.sulku.sulkumail.notifyByDefault
import fi.sulku.sulkumail.notifyChoices
import kotlinx.serialization.Serializable

@Serializable
data class BackgroundSettings(
    val notify: Boolean = notifyByDefault,
    /** The least time between two notifications, of [notifyChoices]. Mail that comes sooner is told about together. */
    val notifyMinutes: Int = notifyChoices.firstOrNull() ?: 0,
    /** Desktop only: closing the window leaves the app in the tray, fetching mail. */
    val keepRunning: Boolean = false,
)
