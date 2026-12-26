package by.rowing.sanbaiteam.server.db

import java.sql.Connection

internal object SchemaMigrator {

    private data class Migration(
        val version: Int,
        val statements: List<String>,
    )

    private const val CREATE_USERS = """
        CREATE TABLE users (
            id TEXT PRIMARY KEY,
            username TEXT NOT NULL UNIQUE,
            password_hash TEXT NOT NULL,
            invite_code TEXT NOT NULL UNIQUE,
            created_at INTEGER NOT NULL
        )
    """

    private const val CREATE_SESSIONS = """
        CREATE TABLE sessions (
            token_hash TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            created_at INTEGER NOT NULL
        )
    """

    private const val CREATE_ACCESS_LINKS = """
        CREATE TABLE access_links (
            trainer_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            athlete_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            created_at INTEGER NOT NULL,
            PRIMARY KEY (trainer_user_id, athlete_user_id)
        )
    """

    private const val CREATE_ATHLETES = """
        CREATE TABLE athletes (
            id TEXT PRIMARY KEY,
            owner_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            name TEXT NOT NULL,
            date_of_birth_millis INTEGER NOT NULL,
            is_male INTEGER NOT NULL,
            speed_coach_serial TEXT,
            server_revision INTEGER NOT NULL
        )
    """

    private const val CREATE_ATHLETE_WEIGHTS = """
        CREATE TABLE athlete_weights (
            athlete_id TEXT NOT NULL REFERENCES athletes(id) ON DELETE CASCADE,
            date_millis INTEGER NOT NULL,
            weight_tenths INTEGER NOT NULL,
            server_revision INTEGER NOT NULL,
            PRIMARY KEY (athlete_id, date_millis)
        )
    """

    private const val CREATE_TRAININGS = """
        CREATE TABLE trainings (
            id TEXT PRIMARY KEY,
            owner_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            date_millis INTEGER NOT NULL,
            type TEXT NOT NULL,
            source_file_extension TEXT,
            source_file_sha256 TEXT,
            source_file_size_bytes INTEGER,
            server_revision INTEGER NOT NULL
        )
    """

    private const val CREATE_TRAINING_PIECES = """
        CREATE TABLE training_pieces (
            training_id TEXT NOT NULL REFERENCES trainings(id) ON DELETE CASCADE,
            order_index INTEGER NOT NULL,
            athlete_id TEXT NOT NULL REFERENCES athletes(id),
            distance_meters INTEGER NOT NULL,
            time_millis INTEGER NOT NULL,
            stroke_rate REAL NOT NULL,
            average_heart_rate INTEGER,
            max_heart_rate INTEGER,
            recovery_heart_rate INTEGER,
            lactate REAL,
            source_file_index INTEGER,
            source_interval_index INTEGER,
            PRIMARY KEY (training_id, order_index)
        )
    """

    private const val CREATE_SYNC_META = """
        CREATE TABLE sync_meta (
            key TEXT PRIMARY KEY,
            value INTEGER NOT NULL
        )
    """

    private const val INITIAL_REVISION = """
        INSERT INTO sync_meta (key, value) VALUES ('revision', 0)
    """

    private const val CREATE_SESSIONS_USER_INDEX = """
        CREATE INDEX idx_sessions_user ON sessions(user_id)
    """

    private const val CREATE_ACCESS_LINKS_ATHLETE_INDEX = """
        CREATE INDEX idx_access_links_athlete ON access_links(athlete_user_id)
    """

    private const val CREATE_ATHLETES_OWNER_INDEX = """
        CREATE INDEX idx_athletes_owner ON athletes(owner_id)
    """

    private const val CREATE_ATHLETES_REVISION_INDEX = """
        CREATE INDEX idx_athletes_revision ON athletes(server_revision)
    """

    private const val CREATE_WEIGHTS_REVISION_INDEX = """
        CREATE INDEX idx_weights_revision ON athlete_weights(server_revision)
    """

    private const val CREATE_TRAININGS_OWNER_INDEX = """
        CREATE INDEX idx_trainings_owner ON trainings(owner_id)
    """

    private const val CREATE_TRAININGS_REVISION_INDEX = """
        CREATE INDEX idx_trainings_revision ON trainings(server_revision)
    """

    private const val CREATE_PIECES_ATHLETE_INDEX = """
        CREATE INDEX idx_pieces_athlete ON training_pieces(athlete_id)
    """

    private val migrations = listOf(
        Migration(
            version = 1,
            statements = listOf(
                CREATE_USERS,
                CREATE_SESSIONS,
                CREATE_ACCESS_LINKS,
                CREATE_ATHLETES,
                CREATE_ATHLETE_WEIGHTS,
                CREATE_TRAININGS,
                CREATE_TRAINING_PIECES,
                CREATE_SYNC_META,
                INITIAL_REVISION,
                CREATE_SESSIONS_USER_INDEX,
                CREATE_ACCESS_LINKS_ATHLETE_INDEX,
                CREATE_ATHLETES_OWNER_INDEX,
                CREATE_ATHLETES_REVISION_INDEX,
                CREATE_WEIGHTS_REVISION_INDEX,
                CREATE_TRAININGS_OWNER_INDEX,
                CREATE_TRAININGS_REVISION_INDEX,
                CREATE_PIECES_ATHLETE_INDEX,
            ),
        )
    )

    fun migrate(connection: Connection) {
        val currentVersion = currentVersion(connection)
        val pending = migrations.filter { it.version > currentVersion }.ifEmpty { return }

        val previousAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            pending.forEach { migration ->
                connection.createStatement().use { statement ->
                    migration.statements.forEach { sql -> statement.execute(sql.trimIndent()) }
                    statement.execute("PRAGMA user_version = ${migration.version}")
                }
            }
            connection.commit()
        } catch (error: Throwable) {
            runCatching { connection.rollback() }
            throw error
        } finally {
            connection.autoCommit = previousAutoCommit
        }
    }

    private fun currentVersion(connection: Connection): Int =
        connection.createStatement().use { statement ->
            statement.executeQuery("PRAGMA user_version").use { result ->
                if (result.next()) result.getInt(1) else 0
            }
        }
}
