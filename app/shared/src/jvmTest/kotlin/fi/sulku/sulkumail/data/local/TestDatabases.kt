package fi.sulku.sulkumail.data.local

import androidx.room.Room
import androidx.sqlite.SQLiteDriver

internal val testKey = ByteArray(32) { it.toByte() }

/** Uses the desktop app's SQLite. */
internal fun inMemoryDatabase(): SulkuMailDatabase =
    createDatabase(Room.inMemoryDatabaseBuilder<SulkuMailDatabase>(), DesktopEncryptedDriver { testKey })

internal fun fileDatabase(path: String, driver: SQLiteDriver = DesktopEncryptedDriver { testKey }): SulkuMailDatabase =
    createDatabase(Room.databaseBuilder<SulkuMailDatabase>(name = path), driver)
