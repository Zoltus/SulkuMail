package fi.sulku.sulkumail

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Runs [action]. Returns null, or if it failed, what to tell the user: the error's own message or [fallback]. */
internal suspend fun errorMessageOf(fallback: String, action: suspend () -> Unit): String? = try {
    action()
    null
} catch (e: Exception) {
    currentCoroutineContext().ensureActive() // Cancelled: rethrow instead of showing an error.
    e.message ?: fallback
}
