package fi.sulku.sulkumail.data.repositories

import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Changes a stored value. [lock] keeps two changes at once from undoing each other. */
internal suspend inline fun <reified T> KSafe.update(lock: Mutex, key: String, default: T, change: (T) -> T) =
    lock.withLock { put(key, change(get(key, default))) }
