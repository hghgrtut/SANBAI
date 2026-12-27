package by.rowing.sanbaiteam.server.auth

import by.rowing.sanbaiteam.server.ApiException
import by.rowing.sanbaiteam.server.Hashing
import by.rowing.sanbaiteam.server.db.Database
import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.auth.dto.AuthResponse
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.util.UUID

internal data class AuthenticatedUser(
    val id: String,
    val username: String,
    val inviteCode: String,
)

private data class StoredUser(
    val id: String,
    val username: String,
    val passwordHash: String,
    val inviteCode: String,
)

internal class AuthService(
    private val database: Database,
    private val passwordHasher: PasswordHasher,
) {

    private val dummyPasswordHash: String = passwordHasher.hash("dummy-password-for-timing-equalization")

    suspend fun register(
        username: String,
        password: String,
    ): AuthResponse {
        val normalizedUsername = normalizeUsername(username = username)
        validateUsername(normalizedUsername)
        validatePassword(password)

        val passwordHash = withContext(Dispatchers.Default) { passwordHasher.hash(password) }
        return database.transaction { connection ->
            if (findStoredUser(connection, normalizedUsername) != null) {
                throw ApiException(
                    status = HttpStatusCode.Conflict,
                    code = ApiErrorCodes.USERNAME_TAKEN,
                    message = "Username is already taken",
                )
            }
            val userId = UUID.randomUUID().toString()
            val inviteCode = generateUniqueInviteCode(connection)
            insertUser(
                connection = connection,
                userId = userId,
                username = normalizedUsername,
                passwordHash = passwordHash,
                inviteCode = inviteCode,
            )
            AuthResponse(
                token = createSession(
                    connection = connection,
                    userId = userId
                ),
                me = MeDto(
                    userId = userId,
                    username = normalizedUsername,
                    inviteCode = inviteCode,
                ),
            )
        }
    }

    suspend fun login(
        username: String,
        password: String,
    ): AuthResponse {
        val normalizedUsername = normalizeUsername(username)
        val passwordBytes = password.toByteArray(Charsets.UTF_8)
        if (passwordBytes.size !in MIN_PASSWORD_BYTES..MAX_PASSWORD_BYTES) {
            throw invalidCredentials()
        }

        val storedUser = database.read { connection -> findStoredUser(connection, normalizedUsername) }
        val verified = withContext(Dispatchers.Default) {
            passwordHasher.verify(
                password = password,
                passwordHash = storedUser?.passwordHash ?: dummyPasswordHash,
            )
        }
        if (storedUser == null || !verified) {
            throw invalidCredentials()
        }

        return database.transaction { connection ->
            val token = createSession(
                connection = connection,
                userId = storedUser.id
            )
            AuthResponse(
                token = token,
                me = MeDto(
                    userId = storedUser.id,
                    username = storedUser.username,
                    inviteCode = storedUser.inviteCode,
                ),
            )
        }
    }

    suspend fun logout(token: String) {
        val tokenHash = Hashing.sha256Hex(token)
        database.transaction { connection ->
            connection.prepareStatement("DELETE FROM sessions WHERE token_hash = ?").use { statement ->
                statement.setString(1, tokenHash)
                statement.executeUpdate()
            }
        }
    }

    suspend fun authenticate(token: String): AuthenticatedUser {
        if (token.isBlank()) throw unauthorized()
        val tokenHash = Hashing.sha256Hex(token)
        return database.read { connection ->
            connection.prepareStatement(
                """
                SELECT u.id, u.$USERNAME, u.$INVITE_CODE
                FROM sessions s
                JOIN users u ON u.id = s.user_id
                WHERE s.token_hash = ?
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, tokenHash)
                statement.executeQuery().use { result ->
                    if (!result.next()) {
                        return@read null
                    }
                    AuthenticatedUser(
                        id = result.getString("id"),
                        username = result.getString(USERNAME),
                        inviteCode = result.getString(INVITE_CODE),
                    )
                }
            }
        } ?: throw unauthorized()
    }

    private fun insertUser(
        connection: Connection,
        userId: String,
        username: String,
        passwordHash: String,
        inviteCode: String,
    ) {
        connection.prepareStatement(
            """
            INSERT INTO users (id, $USERNAME, password_hash, $INVITE_CODE, created_at)
            VALUES (?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { statement ->
            statement.setString(1, userId)
            statement.setString(2, username)
            statement.setString(3, passwordHash)
            statement.setString(4, inviteCode)
            statement.setLong(5, System.currentTimeMillis())
            statement.executeUpdate()
        }
    }

    private fun findStoredUser(
        connection: Connection,
        username: String,
    ): StoredUser? =
        connection.prepareStatement(
            """
            SELECT id, $USERNAME, password_hash, $INVITE_CODE
            FROM users
            WHERE $USERNAME = ?
            """.trimIndent()
        ).use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { result ->
                if (!result.next()) {
                    return@use null
                }
                StoredUser(
                    id = result.getString("id"),
                    username = result.getString(USERNAME),
                    passwordHash = result.getString("password_hash"),
                    inviteCode = result.getString(INVITE_CODE),
                )
            }
        }

    private fun createSession(
        connection: Connection,
        userId: String,
    ): String {
        val token = SecureTokens.newSessionToken()
        connection.prepareStatement(
            "INSERT INTO sessions (token_hash, user_id, created_at) VALUES (?, ?, ?)"
        ).use { statement ->
            statement.setString(1, Hashing.sha256Hex(token))
            statement.setString(2, userId)
            statement.setLong(3, System.currentTimeMillis())
            statement.executeUpdate()
        }
        return token
    }

    private fun generateUniqueInviteCode(connection: Connection): String {
        repeat(MAX_INVITE_CODE_ATTEMPTS) {
            val inviteCode = SecureTokens.newInviteCode()
            val exists = connection.prepareStatement(
                "SELECT 1 FROM users WHERE $INVITE_CODE = ?"
            ).use { statement ->
                statement.setString(1, inviteCode)
                statement.executeQuery().use { result -> result.next() }
            }
            if (!exists) {
                return inviteCode
            }
        }
        throw IllegalStateException("Could not generate a unique invite code")
    }

    private fun normalizeUsername(username: String): String = username.trim().lowercase()

    private fun validateUsername(username: String) {
        if (!USERNAME_PATTERN.matches(username)) {
            throw ApiException(
                status = HttpStatusCode.BadRequest,
                code = ApiErrorCodes.INVALID_REQUEST,
                message = "Username must contain 3-32 lowercase latin letters, digits, '_' or '-'",
            )
        }
    }

    private fun validatePassword(password: String) {
        val size = password.toByteArray(Charsets.UTF_8).size
        if (size !in MIN_PASSWORD_BYTES..MAX_PASSWORD_BYTES) {
            throw ApiException(
                status = HttpStatusCode.BadRequest,
                code = ApiErrorCodes.INVALID_REQUEST,
                message = "Password must contain 8-72 bytes",
            )
        }
    }

    private fun invalidCredentials(): ApiException = ApiException(
        status = HttpStatusCode.Unauthorized,
        code = ApiErrorCodes.INVALID_CREDENTIALS,
        message = "Invalid username or password",
    )

    private fun unauthorized(): ApiException = ApiException(
        status = HttpStatusCode.Unauthorized,
        code = ApiErrorCodes.UNAUTHORIZED,
        message = "Authentication required",
    )

    companion object {

        private val USERNAME_PATTERN = Regex("^[a-z0-9_-]{3,32}$")
        private const val MIN_PASSWORD_BYTES = 8
        private const val MAX_PASSWORD_BYTES = 72
        private const val MAX_INVITE_CODE_ATTEMPTS = 20

        private const val USERNAME = "username"
        private const val INVITE_CODE = "invite_code"
    }
}