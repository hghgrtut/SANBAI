package by.rowing.sanbaiteam.server.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.ArrayDeque

internal class Database private constructor(private val databaseFile: Path) {

    private val writeMutex = Mutex()
    private val writeConnection = openConnection(
        updateSynchronousToNormal = true,
    )
    private val readPoolLock = Any()
    private val idleReadConnections = ArrayDeque<Connection>()
    private val allReadConnections = mutableListOf<Connection>()

    init {
        SchemaMigrator.migrate(writeConnection)
    }

    suspend fun <T> read(block: (Connection) -> T): T = withContext(Dispatchers.IO) {
        val connection = acquireReadConnection()
        try {
            block(connection)
        } finally {
            releaseReadConnection(connection)
        }
    }

    suspend fun <T> transaction(block: (Connection) -> T): T = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val previousAutoCommit = writeConnection.autoCommit
            writeConnection.autoCommit = false
            try {
                val result = block(writeConnection)
                writeConnection.commit()
                result
            } catch (error: Throwable) {
                runCatching { writeConnection.rollback() }
                throw error
            } finally {
                writeConnection.autoCommit = previousAutoCommit
            }
        }
    }

    fun close() {
        val readConnections = synchronized(readPoolLock) {
            val connections = allReadConnections.toList()
            idleReadConnections.clear()
            allReadConnections.clear()
            connections
        }
        readConnections.forEach { connection -> runCatching { connection.close() } }
        if (!writeConnection.isClosed) {
            writeConnection.close()
        }
    }

    private fun acquireReadConnection(): Connection = synchronized(readPoolLock) {
        if (idleReadConnections.isNotEmpty()) {
            return idleReadConnections.removeLast()
        }
        val connection = openConnection(updateSynchronousToNormal = false)
        allReadConnections += connection
        connection
    }

    private fun releaseReadConnection(connection: Connection) {
        synchronized(readPoolLock) {
            if (!connection.isClosed) {
            idleReadConnections.addLast(connection)
                }
        }
    }

    private fun openConnection(updateSynchronousToNormal: Boolean): Connection {
        val connection = DriverManager.getConnection(SQLITE_PREFIX + databaseFile.toAbsolutePath())
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA foreign_keys = ON")
            statement.execute("PRAGMA busy_timeout = $BUSY_TIMEOUT_MILLIS")
            if (updateSynchronousToNormal) {
                statement.execute("PRAGMA journal_mode = WAL")
                statement.execute("PRAGMA synchronous = NORMAL")
            }
        }
        return connection
    }

    companion object {

        private const val SQLITE_PREFIX = "jdbc:sqlite:"
        private const val BUSY_TIMEOUT_MILLIS = 5000

        fun open(databaseFile: Path): Database {
            databaseFile.toAbsolutePath().parent?.let { parent -> Files.createDirectories(parent) }
            return Database(databaseFile = databaseFile.toAbsolutePath())
        }
    }
}