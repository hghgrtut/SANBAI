package by.rowing.sanbaiteam.server.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager

internal class Database private constructor(private val connection: Connection) {

    private val mutex = Mutex()

    suspend fun <T> read(block: (Connection) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block(connection) }
    }

    suspend fun <T> transaction(block: (Connection) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previousAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                val result = block(connection)
                connection.commit()
                result
            } catch (error: Throwable) {
                runCatching { connection.rollback() }
                throw error
            } finally {
                connection.autoCommit = previousAutoCommit
            }
        }
    }

    fun close() {
        if (!connection.isClosed) {
            connection.close()
        }
    }

    companion object {

        private const val SQLITE_PREFIX = "jdbc:sqlite:"
        private const val BUSY_TIMEOUT_MILLIS = 5000

        fun open(databaseFile: Path): Database {
            databaseFile.toAbsolutePath().parent?.let { parent -> Files.createDirectories(parent) }
            val connection = DriverManager.getConnection(SQLITE_PREFIX + databaseFile.toAbsolutePath())
            connection.createStatement().use { statement ->
                statement.execute("PRAGMA foreign_keys = ON")
                statement.execute("PRAGMA journal_mode = WAL")
                statement.execute("PRAGMA synchronous = FULL")
                statement.execute("PRAGMA busy_timeout = $BUSY_TIMEOUT_MILLIS")
            }
            SchemaMigrator.migrate(connection)
            return Database(connection)
        }
    }
}