package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class SyncAccessTest : ApiTestBase() {

    @Test
    fun `late link bumps existing rows so trainer receives them`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val trainer = client.register("trainer")
        val athleteId = newUuid()
        val trainingId = newUuid()

        val pushed = client.push(
            token = athlete.token,
            request = SyncPushRequest(
                athletes = listOf(athleteDto(id = athleteId)),
                weights = listOf(weightDto(athleteId = athleteId)),
                trainings = listOf(
                    trainingDto(
                        id = trainingId,
                        pieces = listOf(pieceDto(athleteId = athleteId)),
                    )
                ),
            ),
        )
        assertEquals(1L, pushed.revision)

        val trainerBeforeLink = client.pull(
            token = trainer.token,
            since = 0L
        )
        assertEquals(1L, trainerBeforeLink.revision)
        assertTrue(trainerBeforeLink.athletes.isEmpty())
        assertTrue(trainerBeforeLink.weights.isEmpty())
        assertTrue(trainerBeforeLink.trainings.isEmpty())

        val trainerAtCursor = client.pull(
            token = trainer.token,
            since = 1L
        )
        assertEquals(1L, trainerAtCursor.revision)
        assertTrue(trainerAtCursor.athletes.isEmpty())

        val linked = client.link(
            token = athlete.token,
            inviteCode = trainer.me.inviteCode
        )
        assertEquals(false, linked.alreadyLinked)

        val trainerAfterLink = client.pull(
            token = trainer.token,
            since = 1L
        )
        assertEquals(2L, trainerAfterLink.revision)
        assertEquals(1, trainerAfterLink.athletes.size)
        assertEquals(athleteId, trainerAfterLink.athletes.single().id)
        assertEquals(athlete.me.userId, trainerAfterLink.athletes.single().ownerAccountId)
        assertEquals(1, trainerAfterLink.weights.size)
        assertEquals(1, trainerAfterLink.trainings.size)
        assertEquals(1, trainerAfterLink.trainings.single().pieces.size)

        val repeatedLink = client.link(
            token = athlete.token,
            inviteCode = trainer.me.inviteCode
        )
        assertEquals(true, repeatedLink.alreadyLinked)
        val trainerAfterRepeatedLink = client.pull(
            token = trainer.token,
            since = 2L
        )
        assertEquals(2L, trainerAfterRepeatedLink.revision)
        assertTrue(trainerAfterRepeatedLink.athletes.isEmpty())
    }

    @Test
    fun `trainer only reads linked athletes and their files`() = runServer(tempDir()) { client ->
        val athleteA = client.register("athlete_a")
        val athleteB = client.register("athlete_b")
        val trainerA = client.register("trainer_a")
        val trainerB = client.register("trainer_b")
        val athleteAId = newUuid()
        val athleteBId = newUuid()
        val trainingAId = newUuid()
        val trainingBId = newUuid()
        val bytesA = byteArrayOf(1, 1, 1)
        val bytesB = byteArrayOf(2, 2, 2)

        client.seedAthleteWithTraining(athleteA.token, athleteAId, trainingAId, "A", bytesA)
        client.seedAthleteWithTraining(athleteB.token, athleteBId, trainingBId, "B", bytesB)
        client.link(athleteA.token, trainerA.me.inviteCode)
        client.link(athleteB.token, trainerB.me.inviteCode)

        val pulledByTrainerA = client.pull(
            token = trainerA.token,
            since = 0L
        )
        assertEquals(listOf(athleteAId), pulledByTrainerA.athletes.map { it.id })
        assertEquals(listOf(trainingAId), pulledByTrainerA.trainings.map { it.id })

        val pulledByTrainerB = client.pull(
            token = trainerB.token,
            since = 0L
        )
        assertEquals(listOf(athleteBId), pulledByTrainerB.athletes.map { it.id })
        assertEquals(listOf(trainingBId), pulledByTrainerB.trainings.map { it.id })

        val ownFile = client.downloadFile(
            token = trainerA.token,
            trainingId = trainingAId
        )
        ownFile.requireStatus(
            expected = HttpStatusCode.OK,
            context = "linked trainer downloads file"
        )
        assertContentEquals(bytesA, ownFile.bodyAsBytes())

        val foreignTrainerFile = client.downloadFile(
            token = trainerB.token,
            trainingId = trainingAId
        )
        assertApiError(
            response = foreignTrainerFile,
            expectedStatus = HttpStatusCode.NotFound,
            expectedCode = ApiErrorCodes.NOT_FOUND
        )

        val foreignAthleteFile = client.downloadFile(
            token = athleteB.token,
            trainingId = trainingAId
        )
        assertApiError(
            response = foreignAthleteFile,
            expectedStatus = HttpStatusCode.NotFound,
            expectedCode = ApiErrorCodes.NOT_FOUND
        )

        val anonymousFile = client.get("/api/v1/files/$trainingAId")
        assertApiError(
            response = anonymousFile,
            expectedStatus = HttpStatusCode.Unauthorized,
            expectedCode = ApiErrorCodes.UNAUTHORIZED
        )
    }

    @Test
    fun `trainer cannot write athlete data`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val trainer = client.register("trainer")
        val athleteId = newUuid()
        client.push(
            token = athlete.token,
            request = SyncPushRequest(athletes = listOf(athleteDto(id = athleteId))),
        )
        client.link(
            token = athlete.token,
            inviteCode = trainer.me.inviteCode,
        )

        val trainerWritesAthlete = client.postSyncPush(
            token = trainer.token,
            request = SyncPushRequest(weights = listOf(weightDto(athleteId = athleteId))),
        )
        assertApiError(
            response = trainerWritesAthlete,
            expectedStatus = HttpStatusCode.Forbidden,
            expectedCode = ApiErrorCodes.FORBIDDEN
        )
    }

    @Test
    fun `push rolls back when referencing foreign athlete`() = runServer(tempDir()) { client ->
        val ownerA = client.register(username = "owner_a")
        val ownerB = client.register(username = "owner_b")
        val athleteAId = newUuid()
        val trainingAId = newUuid()

        val firstRevision = client.pushInitialRows(
            token = ownerA.token,
            athleteId = athleteAId,
            trainingId = trainingAId,
        )
        assertEquals(1L, firstRevision)

        val rolledBackAthleteId = newUuid()
        val foreignWeight = client.postSyncPush(
            token = ownerB.token,
            request = SyncPushRequest(
                athletes = listOf(athleteDto(id = rolledBackAthleteId)),
                weights = listOf(weightDto(athleteId = athleteAId)),
            ),
        )
        assertApiError(foreignWeight, HttpStatusCode.Forbidden, ApiErrorCodes.FORBIDDEN)

        val bAfterRollback = client.pull(
            token = ownerB.token,
            since = 0L
        )
        assertTrue(bAfterRollback.athletes.isEmpty())
        assertTrue(bAfterRollback.weights.isEmpty())
        assertEquals(1L, bAfterRollback.revision)
    }

    @Test
    fun `push rolls back on unknown athlete reference`() = runServer(tempDir()) { client ->
        val owner = client.register(username = "owner")
        val pushed = client.pushInitialRows(
            token = owner.token,
            athleteId = newUuid(),
            trainingId = newUuid(),
        )
        assertEquals(1L, pushed)

        val unknownAthleteId = newUuid()
        val rolledBackAthleteId = newUuid()
        val unknownReference = client.postSyncPush(
            token = owner.token,
            request = SyncPushRequest(
                athletes = listOf(athleteDto(id = rolledBackAthleteId)),
                trainings = listOf(
                    trainingDto(
                        id = newUuid(),
                        pieces = listOf(pieceDto(athleteId = unknownAthleteId)),
                    )
                ),
            ),
        )
        assertApiError(
            response = unknownReference,
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.UNKNOWN_ATHLETE
        )

        val afterUnknown = client.pull(
            token = owner.token,
            since = 0L
        )
        assertEquals(1L, afterUnknown.revision)
        assertTrue(afterUnknown.athletes.none { it.id == rolledBackAthleteId })
    }

    @Test
    fun `push rejects updates to foreign trainings and pieces`() = runServer(tempDir()) { client ->
        val ownerA = client.register(username = "owner_a")
        val ownerB = client.register(username = "owner_b")
        val athleteAId = newUuid()
        val trainingAId = newUuid()

        client.pushInitialRows(
            token = ownerA.token,
            athleteId = athleteAId,
            trainingId = trainingAId,
        )
        val athleteBId = newUuid()
        val second = client.push(
            token = ownerB.token,
            request = SyncPushRequest(athletes = listOf(athleteDto(id = athleteBId))),
        )
        assertEquals(2L, second.revision)

        val foreignTraining = client.postSyncPush(
            token = ownerB.token,
            request = SyncPushRequest(
                trainings = listOf(
                    trainingDto(
                        id = trainingAId,
                        pieces = listOf(pieceDto(athleteId = athleteBId)),
                    )
                ),
            ),
        )
        assertApiError(foreignTraining, HttpStatusCode.Forbidden, ApiErrorCodes.FORBIDDEN)

        val foreignPiece = client.postSyncPush(
            token = ownerB.token,
            request = SyncPushRequest(
                trainings = listOf(
                    trainingDto(
                        id = newUuid(),
                        pieces = listOf(pieceDto(athleteId = athleteAId)),
                    )
                ),
            ),
        )
        assertApiError(foreignPiece, HttpStatusCode.Forbidden, ApiErrorCodes.FORBIDDEN)

        val bFinal = client.pull(
            token = ownerB.token,
            since = 0L
        )
        assertEquals(2L, bFinal.revision)
        assertEquals(listOf(athleteBId), bFinal.athletes.map { it.id })
        assertTrue(bFinal.trainings.isEmpty())

        val aFinal = client.pull(
            token = ownerA.token,
            since = 0L
        )
        assertEquals(listOf(athleteAId), aFinal.athletes.map { it.id })
        assertEquals(listOf(trainingAId), aFinal.trainings.map { it.id })
    }
}

private suspend fun HttpClient.seedAthleteWithTraining(
    token: String,
    athleteId: String,
    trainingId: String,
    name: String,
    fileBytes: ByteArray,
) {
    push(
        token = token,
        request = SyncPushRequest(
            athletes = listOf(
                athleteDto(
                    id = athleteId,
                    name = name,
                )
            ),
            trainings = listOf(
                trainingDto(
                    id = trainingId,
                    pieces = listOf(pieceDto(athleteId = athleteId)),
                    sourceFileExtension = "fit",
                    sourceFileBase64 = base64Of(fileBytes),
                )
            ),
        ),
    )
}
