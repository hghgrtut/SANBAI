package by.rowing.sanbaiteam.server.links

import by.rowing.sanbaiteam.server.ApiException
import by.rowing.sanbaiteam.server.auth.AuthenticatedUser
import by.rowing.sanbaiteam.server.db.Database
import by.rowing.sanbaiteam.server.db.RevisionStore
import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.link.dto.LinkResponse
import io.ktor.http.HttpStatusCode
import java.sql.Connection

private data class TrainerRow(
    val id: String,
    val username: String,
)

internal class LinkService(private val database: Database) {

    suspend fun linkByInviteCode(
        user: AuthenticatedUser,
        inviteCode: String,
    ): LinkResponse {
        val normalizedCode = inviteCode.uppercase().filter { it.isLetterOrDigit() }.ifEmpty {
            throw ApiException(
                status = HttpStatusCode.BadRequest,
                code = ApiErrorCodes.INVALID_REQUEST,
                message = "Invite code is required",
            )
        }
        return database.transaction { connection ->
            val trainer = findTrainerByInviteCode(
                connection = connection,
                inviteCode = normalizedCode
            ) ?: throw ApiException(
                status = HttpStatusCode.NotFound,
                code = ApiErrorCodes.INVITE_NOT_FOUND,
                message = "Invite code not found",
            )
            if (trainer.id == user.id) {
                throw ApiException(
                    status = HttpStatusCode.BadRequest,
                    code = ApiErrorCodes.OWN_INVITE_CODE,
                    message = "Cannot use own invite code",
                )
            }
            if (linkExists(connection, trainer.id, user.id)) {
                return@transaction LinkResponse(
                    trainerUsername = trainer.username,
                    alreadyLinked = true,
                )
            }

            connection.prepareStatement(
                """
                INSERT INTO access_links (trainer_user_id, athlete_user_id, created_at)
                VALUES (?, ?, ?)
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, trainer.id)
                statement.setString(2, user.id)
                statement.setLong(3, System.currentTimeMillis())
                statement.executeUpdate()
            }
            val revision = RevisionStore.next(connection)
            RevisionStore.bumpOwnedRows(
                connection = connection,
                ownerId = user.id,
                revision = revision,
            )
            LinkResponse(
                trainerUsername = trainer.username,
                alreadyLinked = false,
            )
        }
    }

    private fun findTrainerByInviteCode(
        connection: Connection,
        inviteCode: String,
    ): TrainerRow? =
        connection.prepareStatement("SELECT id, username FROM users WHERE invite_code = ?").use { statement ->
            statement.setString(1, inviteCode)
            statement.executeQuery().use { result ->
                if (!result.next()) return@use null
                TrainerRow(
                    id = result.getString("id"),
                    username = result.getString("username"),
                )
            }
        }

    private fun linkExists(
        connection: Connection,
        trainerId: String,
        athleteId: String,
    ): Boolean =
        connection.prepareStatement(
            "SELECT 1 FROM access_links WHERE trainer_user_id = ? AND athlete_user_id = ?"
        ).use { statement ->
            statement.setString(1, trainerId)
            statement.setString(2, athleteId)
            statement.executeQuery().use { result -> result.next() }
        }
}