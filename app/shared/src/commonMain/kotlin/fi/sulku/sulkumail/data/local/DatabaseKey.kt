package fi.sulku.sulkumail.data.local

import eu.anifantakis.lib.ksafe.KSafe
import eu.anifantakis.lib.ksafe.KSafeEncryptedProtection
import eu.anifantakis.lib.ksafe.getOrCreateSecret

/** The random 256-bit key of the mail database. KSafe keeps it encrypted, with its own key in the OS secret store. */
class DatabaseKey(private val store: KSafe) {
    /** Throws if there is a key but it can't be read, e.g. on another device or after a Windows password reset. */
    suspend fun getOrCreate(): ByteArray =
        // Not in the phone's separate security chip, the default: reading it from there takes 0.3 s on every start.
        store.getOrCreateSecret(NAME, protection = KSafeEncryptedProtection.DEFAULT)

    /** The next [getOrCreate] makes a new key. The database can't be read with that, so it starts empty. */
    suspend fun forget() = store.delete("ksafe_secret_$NAME") // the name KSafe stores it under

    private companion object {
        const val NAME = "main_db"
    }
}
