package by.rowing.sanbaiteam.server.db

import java.sql.Connection

internal object RevisionStore {

    private const val KEY_REVISION = "revision"

    fun current(connection: Connection): Long =
        connection.prepareStatement("SELECT value FROM sync_meta WHERE key = ?").use { statement ->
            statement.setString(1, KEY_REVISION)
            statement.executeQuery().use { result ->
                if (result.next()) result.getLong(1) else 0L
            }
        }

    fun next(connection: Connection): Long {
        val revision = current(connection) + 1L
        connection.prepareStatement("UPDATE sync_meta SET value = ? WHERE key = ?").use { statement ->
            statement.setLong(1, revision)
            statement.setString(2, KEY_REVISION)
            statement.executeUpdate()
        }
        return revision
    }

    /**
     * Помечает все синхронизируемые строки владельца новой ревизией.
     *
     * Нужно при появлении новой связи с тренером: его курсор мог уже уйти
     * вперёд, и без bump тренер не получил бы ранее загруженные данные.
     */
    fun bumpOwnedRows(
        connection: Connection,
        ownerId: String,
        revision: Long,
    ) {
        connection.prepareStatement(
            "UPDATE athletes SET server_revision = ? WHERE owner_id = ?"
        ).use { statement ->
            statement.setLong(1, revision)
            statement.setString(2, ownerId)
            statement.executeUpdate()
        }
        connection.prepareStatement(
            """
            UPDATE athlete_weights
            SET server_revision = ?
            WHERE athlete_id IN (SELECT id FROM athletes WHERE owner_id = ?)
            """.trimIndent()
        ).use { statement ->
            statement.setLong(1, revision)
            statement.setString(2, ownerId)
            statement.executeUpdate()
        }
        connection.prepareStatement(
            "UPDATE trainings SET server_revision = ? WHERE owner_id = ?"
        ).use { statement ->
            statement.setLong(1, revision)
            statement.setString(2, ownerId)
            statement.executeUpdate()
        }
    }
}