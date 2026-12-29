package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.server.auth.PasswordHasher
import by.rowing.sanbaiteam.server.db.Database
import java.nio.file.Path
import java.nio.file.Paths
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

internal class PasswordHasherTest {

    private val hasher = PasswordHasher(cost = 4)

    @Test
    fun `hash verifies the original password and rejects another one`() {
        val hash = hasher.hash("correct-horse")

        assertNotEquals("correct-horse", hash)
        assertTrue(hash.startsWith("\$2"))
        assertTrue(
            actual = hasher.verify(
                password = "correct-horse",
                passwordHash = hash
            )
        )
        assertFalse(
            actual = hasher.verify(
                password = "correct-horse-2",
                passwordHash = hash
            )
        )
        assertFalse(
            actual = hasher.verify(
                password = "",
                passwordHash = hash
            )
        )
    }

    @Test
    fun `same password produces different salted hashes`() {
        val first = hasher.hash(password = "correct-horse")
        val second = hasher.hash(password = "correct-horse")

        assertNotEquals(first, second)
        assertTrue(
            actual = hasher.verify(
                password = "correct-horse",
                passwordHash = first
            )
        )
        assertTrue(
            actual = hasher.verify(
                password = "correct-horse",
                passwordHash = second
            )
        )
    }

    @Test
    fun `malformed stored hash is reported as mismatch`() {
        assertFalse(
            actual = hasher.verify(
                password = "correct-horse",
                passwordHash = "not-a-bcrypt-hash"
            )
        )
        assertFalse(
            actual = hasher.verify(
                password = "correct-horse",
                passwordHash = ""
            )
        )
    }
}

internal class SchemaMigratorTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun `opening fresh database creates v1 schema and reopening is safe`() {
        val databaseFile: Path = tempFolder.newFile("fresh.db").toPath()

        Database.open(databaseFile).close()

        val expectedTables = setOf(
            "users",
            "sessions",
            "access_links",
            "athletes",
            "athlete_weights",
            "trainings",
            "training_pieces",
            "sync_meta",
        )
        connect(databaseFile).use { connection ->
            assertEquals(1, userVersion(connection))
            assertEquals(expectedTables, tableNames(connection))
            val revision = connection.createStatement().use { statement ->
                statement.executeQuery("SELECT value FROM sync_meta WHERE key = 'revision'").use { result ->
                    assertTrue(result.next())
                    result.getLong(1)
                }
            }
            assertEquals(0L, revision)
        }

        Database.open(databaseFile).close()

        connect(databaseFile).use { connection ->
            assertEquals(1, userVersion(connection))
            assertEquals(expectedTables, tableNames(connection))
        }
    }

    private fun connect(databaseFile: Path) =
        DriverManager.getConnection("jdbc:sqlite:${databaseFile.toAbsolutePath()}")

    private fun userVersion(connection: java.sql.Connection): Int =
        connection.createStatement().use { statement ->
            statement.executeQuery("PRAGMA user_version").use { result ->
                assertTrue(result.next())
                result.getInt(1)
            }
        }

    private fun tableNames(connection: java.sql.Connection): Set<String> {
        val names = mutableSetOf<String>()
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { result ->
                while (result.next()) {
                    names += result.getString("name")
                }
            }
        }
        return names
    }
}

internal class ServerConfigTest {

    @Test
    fun `defaults are local and conservative`() {
        val config = ServerConfig.fromEnvironment(emptyMap())

        assertEquals("127.0.0.1", config.host)
        assertEquals(8080, config.port)
        assertEquals(Paths.get("sanbai-data"), config.dataDir)
        assertEquals(32L * 1024L * 1024L, config.maxPushBytes)
        assertEquals(12, config.bcryptCost)
    }

    @Test
    fun `environment overrides are parsed and cost is clamped`() {
        val config = ServerConfig.fromEnvironment(
            mapOf(
                "SANBAI_HOST" to "0.0.0.0",
                "SANBAI_PORT" to "9090",
                "SANBAI_DATA_DIR" to "/tmp/sanbai-data",
                "SANBAI_MAX_PUSH_BYTES" to "1048576",
                "SANBAI_BCRYPT_COST" to "10",
            )
        )
        assertEquals("0.0.0.0", config.host)
        assertEquals(9090, config.port)
        assertEquals(Paths.get("/tmp/sanbai-data"), config.dataDir)
        assertEquals(1_048_576L, config.maxPushBytes)
        assertEquals(10, config.bcryptCost)

        val low = ServerConfig.fromEnvironment(mapOf("SANBAI_BCRYPT_COST" to "1"))
        assertEquals(4, low.bcryptCost)
        val high = ServerConfig.fromEnvironment(mapOf("SANBAI_BCRYPT_COST" to "99"))
        assertEquals(16, high.bcryptCost)
        val invalid = ServerConfig.fromEnvironment(
            mapOf(
                "SANBAI_PORT" to "not-a-port",
                "SANBAI_MAX_PUSH_BYTES" to "not-a-number",
                "SANBAI_BCRYPT_COST" to "not-a-number",
            )
        )
        assertEquals(8080, invalid.port)
        assertEquals(32L * 1024L * 1024L, invalid.maxPushBytes)
        assertEquals(12, invalid.bcryptCost)

        val outOfRange = ServerConfig.fromEnvironment(
            mapOf(
                "SANBAI_PORT" to "70000",
                "SANBAI_MAX_PUSH_BYTES" to "0",
            )
        )
        assertEquals(8080, outOfRange.port)
        assertEquals(32L * 1024L * 1024L, outOfRange.maxPushBytes)
    }

    @Test
    fun `invalid programmatic config is rejected`() {
        assertFailsWith<IllegalArgumentException> { ServerConfig(port = 0) }
        assertFailsWith<IllegalArgumentException> { ServerConfig(maxPushBytes = 0L) }
        assertFailsWith<IllegalArgumentException> { RateLimitConfig(maxRequests = 0) }
    }
}

internal class HashingTest {

    @Test
    fun `sha256 matches known test vector and is lowercase hex`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Hashing.sha256Hex("abc"),
        )
        assertEquals(64, Hashing.sha256Hex("abc").length)
    }
}