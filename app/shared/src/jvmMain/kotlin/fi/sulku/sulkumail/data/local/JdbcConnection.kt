package fi.sulku.sulkumail.data.local

import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLITE_DATA_TEXT
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Types

/** Lets Room use a JDBC connection. Room uses each one from a single coroutine at a time. */
internal class JdbcConnection(private val connection: Connection) : SQLiteConnection {
    private var inTransaction = false

    /** JDBC can't tell, so it's followed from the statements: Room starts and ends its transactions with SQL. */
    override fun inTransaction(): Boolean = inTransaction

    override fun prepare(sql: String): SQLiteStatement = translateErrors {
        val statement = connection.prepareStatement(sql)
        when (sql.trimStart().takeWhile { it.isLetter() }.uppercase()) {
            "BEGIN" -> JdbcStatement(statement, onDone = { inTransaction = true })
            "COMMIT", "END" -> JdbcStatement(statement, onDone = { inTransaction = false })
            // Also over when this fails: then SQLite has already rolled back by itself, e.g. because the disk is full.
            "ROLLBACK" -> if (rollbackToSavepoint.containsMatchIn(sql)) JdbcStatement(statement)
            else JdbcStatement(statement, onDone = { inTransaction = false }, onFailed = { inTransaction = false })
            else -> JdbcStatement(statement)
        }
    }

    override fun close() = translateErrors { connection.close() }

    private companion object {
        val rollbackToSavepoint = Regex("""\bTO\b""", RegexOption.IGNORE_CASE)
    }
}

private class JdbcStatement(
    private val statement: PreparedStatement,
    private val onDone: () -> Unit = {},
    private val onFailed: () -> Unit = {},
) : SQLiteStatement {
    // Read now, because JDBC forgets the names when it reaches the last row.
    private val columns: List<String> = try {
        statement.metaData.let { data -> List(data.columnCount) { data.getColumnName(it + 1) } }
    } catch (_: SQLException) {
        emptyList() // Not a query. JDBC throws instead of answering 0.
    }
    private var isExecuted = false
    private var rows: ResultSet? = null
    private val row: ResultSet get() = rows ?: throw SQLiteException("There is no row")

    override fun step(): Boolean = translateErrors {
        if (!isExecuted) {
            isExecuted = true
            try {
                if (statement.execute()) rows = statement.resultSet
            } catch (e: SQLException) {
                onFailed()
                throw e
            }
            onDone()
        }
        rows?.next() == true
    }

    override fun reset() = translateErrors {
        rows?.close()
        rows = null
        isExecuted = false
    }

    override fun close() = translateErrors { statement.close() }

    // Both JDBC and SQLite count parameters from 1.
    override fun bindBlob(index: Int, value: ByteArray) = translateErrors { statement.setBytes(index, value) }
    override fun bindDouble(index: Int, value: Double) = translateErrors { statement.setDouble(index, value) }
    override fun bindLong(index: Int, value: Long) = translateErrors { statement.setLong(index, value) }
    override fun bindText(index: Int, value: String) = translateErrors { statement.setString(index, value) }
    override fun bindNull(index: Int) = translateErrors { statement.setNull(index, Types.NULL) }
    override fun clearBindings() = translateErrors { statement.clearParameters() }

    // JDBC counts columns from 1, SQLite from 0.
    override fun getBlob(index: Int): ByteArray = translateErrors { row.getBytes(index + 1) ?: ByteArray(0) }
    override fun getDouble(index: Int): Double = translateErrors { row.getDouble(index + 1) }
    override fun getLong(index: Int): Long = translateErrors { row.getLong(index + 1) }
    override fun getText(index: Int): String = translateErrors { row.getString(index + 1).orEmpty() }
    override fun isNull(index: Int): Boolean = translateErrors {
        row.getLong(index + 1) // JDBC only tells after reading, and this doesn't copy a long text.
        row.wasNull()
    }

    override fun getColumnCount(): Int = columns.size
    override fun getColumnName(index: Int): String = columns[index]
    override fun getColumnType(index: Int): Int = translateErrors {
        when (row.getObject(index + 1)) {
            null -> SQLITE_DATA_NULL
            is ByteArray -> SQLITE_DATA_BLOB
            is String -> SQLITE_DATA_TEXT
            is Double -> SQLITE_DATA_FLOAT
            else -> SQLITE_DATA_INTEGER
        }
    }
}

/** Room only knows its own exception. */
private inline fun <T> translateErrors(action: () -> T): T = try {
    action()
} catch (e: SQLException) {
    throw SQLiteException(e.message ?: "The database failed").apply { initCause(e) }
}
