package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class SyncPushPullTest : ApiTestBase() {

    @Test
    fun `push then pull returns normalized snapshot without file bytes`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val athleteId = newUuid()
        val trainingId = newUuid()
        val fileBytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7)
        val piece = pieceDto(athleteId = athleteId)
        val request = SyncPushRequest(
            athletes = listOf(athleteDto(id = athleteId)),
            weights = listOf(weightDto(athleteId = athleteId)),
            trainings = listOf(
                trainingDto(
                    id = trainingId,
                    pieces = listOf(piece),
                    sourceFileExtension = ".FIT",
                    sourceFileBase64 = base64Of(fileBytes),
                    sourceFileSha256 = "client-sha-is-ignored",
                    sourceFileSizeBytes = 999_999L,
                )
            ),
        )

        val pushed = client.push(
            token = athlete.token,
            request = request
        )
        assertEquals(1L, pushed.revision)

        val pulled = client.pull(
            token = athlete.token,
            since = 0L
        )
        assertEquals(1L, pulled.revision)
        assertEquals(1, pulled.athletes.size)
        val pulledAthlete = pulled.athletes.single()
        assertEquals(athleteId, pulledAthlete.id)
        assertEquals(athlete.me.userId, pulledAthlete.ownerAccountId)
        assertEquals("Иван", pulledAthlete.name)
        assertEquals("SC-1", pulledAthlete.speedCoachSerial)

        assertEquals(1, pulled.weights.size)
        val pulledWeight = pulled.weights.single()
        assertEquals(athleteId, pulledWeight.athleteId)
        assertEquals(athlete.me.userId, pulledWeight.ownerAccountId)
        assertEquals(755, pulledWeight.weightTenths)

        assertEquals(1, pulled.trainings.size)
        val pulledTraining = pulled.trainings.single()
        assertEquals(trainingId, pulledTraining.id)
        assertEquals(athlete.me.userId, pulledTraining.ownerAccountId)
        assertEquals("SINGLE", pulledTraining.type)
        assertEquals("fit", pulledTraining.sourceFileExtension)
        assertEquals(Hashing.sha256Hex(fileBytes), pulledTraining.sourceFileSha256)
        assertEquals(fileBytes.size.toLong(), pulledTraining.sourceFileSizeBytes)
        assertNull(pulledTraining.sourceFileBase64)
        assertEquals(listOf(piece), pulledTraining.pieces)

        val fileResponse = client.downloadFile(athlete.token, trainingId)
        fileResponse.requireStatus(
            expected = HttpStatusCode.OK,
            context = "download own file"
        )
        assertContentEquals(fileBytes, fileResponse.bodyAsBytes())
    }

    @Test
    fun `uppercase uuids are normalized to canonical lowercase`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val athleteId = newUuid()
        val trainingId = newUuid()

        client.push(
            token = athlete.token,
            request = SyncPushRequest(
                athletes = listOf(athleteDto(id = athleteId.uppercase())),
                trainings = listOf(
                    trainingDto(
                        id = trainingId.uppercase(),
                        pieces = listOf(pieceDto(athleteId = athleteId.uppercase())),
                    )
                ),
            ),
        )

        val pulled = client.pull(athlete.token, since = 0L)
        assertEquals(athleteId, pulled.athletes.single().id)
        assertEquals(trainingId, pulled.trainings.single().id)
        assertEquals(athleteId, pulled.trainings.single().pieces.single().athleteId)
    }

    @Test
    fun `pull returns only rows newer than cursor`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val athleteId = newUuid()
        val trainingId = newUuid()
        val weightDate = 1_700_000_000_000L

        val first = client.pushInitialRows(
            token = athlete.token,
            athleteId = athleteId,
            trainingId = trainingId,
        )
        assertEquals(1L, first)

        val second = client.pushWeightUpdate(
            token = athlete.token,
            athleteId = athleteId,
            weightDate = weightDate,
            weightTenths = 710,
        )
        assertEquals(2L, second)

        val afterSecond = client.pull(
            token = athlete.token,
            since = first
        )
        assertEquals(2L, afterSecond.revision)
        assertTrue(afterSecond.athletes.isEmpty())
        assertTrue(afterSecond.trainings.isEmpty())
        assertEquals(1, afterSecond.weights.size)
        assertEquals(710, afterSecond.weights.single().weightTenths)

        val third = client.pushTrainingUpdate(
            token = athlete.token,
            trainingId = trainingId,
            athleteId = athleteId,
            timeMillis = 400_000L,
        )
        assertEquals(3L, third)

        val afterThird = client.pull(
            token = athlete.token,
            since = second
        )
        assertEquals(3L, afterThird.revision)
        assertTrue(afterThird.athletes.isEmpty())
        assertTrue(afterThird.weights.isEmpty())
        assertEquals(1, afterThird.trainings.size)
        assertEquals(400_000L, afterThird.trainings.single().pieces.single().timeMillis)

        val upToDate = client.pull(
            token = athlete.token,
            since = third
        )
        assertEquals(3L, upToDate.revision)
        assertTrue(upToDate.athletes.isEmpty())
        assertTrue(upToDate.weights.isEmpty())
        assertTrue(upToDate.trainings.isEmpty())
    }

    @Test
    fun `pull handles future and negative cursors and empty push`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val athleteId = newUuid()
        val trainingId = newUuid()

        val pushed = client.pushInitialRows(
            token = athlete.token,
            athleteId = athleteId,
            trainingId = trainingId,
        )
        assertEquals(1L, pushed)

        val futureCursor = client.pull(
            token = athlete.token,
            since = 999L
        )
        assertEquals(1L, futureCursor.revision)
        assertTrue(futureCursor.athletes.isEmpty())
        assertTrue(futureCursor.trainings.isEmpty())

        val negativeCursor = client.pull(
            token = athlete.token,
            since = -5L
        )
        assertEquals(1L, negativeCursor.revision)
        assertEquals(1, negativeCursor.athletes.size)
        assertEquals(1, negativeCursor.trainings.size)

        val emptyPush = client.push(
            token = athlete.token,
            request = SyncPushRequest()
        )
        assertEquals(1L, emptyPush.revision)
    }

    @Test
    fun `push applies last write wins and replaces pieces and files`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val athleteId = newUuid()
        val trainingId = newUuid()
        val weightDate = 1_700_000_000_000L
        val firstBytes = byteArrayOf(10, 20, 30)
        val secondBytes = byteArrayOf(40, 50, 60, 70)

        client.pushLwwBaseline(
            token = athlete.token,
            athleteId = athleteId,
            trainingId = trainingId,
            weightDate = weightDate,
            fileBytes = firstBytes,
        )

        val secondRevision = client.pushLwwUpdate(
            token = athlete.token,
            athleteId = athleteId,
            trainingId = trainingId,
            weightDate = weightDate,
        )
        assertEquals(2L, secondRevision)

        val pulled = client.pull(athlete.token, since = 0L)
        assertEquals("Новое имя", pulled.athletes.single().name)
        assertEquals(1, pulled.weights.size)
        assertEquals(720, pulled.weights.single().weightTenths)

        val training = pulled.trainings.single()
        assertEquals(1_800_000_000_000L, training.dateMillis)
        assertEquals("DOUBLE", training.type)
        assertEquals(1, training.pieces.size)
        assertEquals(5, training.pieces.single().order)
        assertEquals(500, training.pieces.single().distanceMeters)
        assertEquals("fit", training.sourceFileExtension)
        assertEquals(Hashing.sha256Hex(firstBytes), training.sourceFileSha256)
        assertEquals(firstBytes.size.toLong(), training.sourceFileSizeBytes)

        val originalFile = client.downloadFile(athlete.token, trainingId)
        originalFile.requireStatus(
            expected = HttpStatusCode.OK,
            context = "original file after metadata rewrite"
        )
        assertContentEquals(firstBytes, originalFile.bodyAsBytes())

        val third = client.push(
            athlete.token,
            SyncPushRequest(
                trainings = listOf(
                    trainingDto(
                        id = trainingId,
                        dateMillis = 1_800_000_000_000L,
                        type = "DOUBLE",
                        sourceFileExtension = ".CSV",
                        sourceFileBase64 = base64Of(secondBytes),
                    )
                ),
            ),
        )
        assertEquals(3L, third.revision)

        val afterThird = client.pull(
            token = athlete.token,
            since = secondRevision
        )
        val updated = afterThird.trainings.single()
        assertEquals("csv", updated.sourceFileExtension)
        assertEquals(Hashing.sha256Hex(secondBytes), updated.sourceFileSha256)
        assertEquals(secondBytes.size.toLong(), updated.sourceFileSizeBytes)
        assertTrue(updated.pieces.isEmpty())

        val replacedFile = client.downloadFile(
            token = athlete.token,
            trainingId = trainingId
        )
        replacedFile.requireStatus(
            expected = HttpStatusCode.OK,
            context = "replaced file"
        )
        assertContentEquals(secondBytes, replacedFile.bodyAsBytes())
    }

    @Test
    fun `push and pull validate request payloads`() = runServer(tempDir()) { client ->
        val athlete = client.register("athlete")
        val athleteId = newUuid()
        client.push(
            token = athlete.token,
            request = SyncPushRequest(athletes = listOf(athleteDto(id = athleteId)))
        )
        val revision = client.pull(token = athlete.token).revision
        client.assertInvalidPushesRejected(
            token = athlete.token,
            athleteId = athleteId
        )

        val unchanged = client.pull(
            token = athlete.token,
            since = 0L
        )
        assertEquals(revision, unchanged.revision)
        assertEquals(1, unchanged.athletes.size)
        assertTrue(unchanged.trainings.isEmpty())

        val badSince = client.get("/api/v1/sync/pull?since=abc") { bearerAuth(athlete.token) }
        assertApiError(
            response = badSince,
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST
        )

        val missingFile = client.downloadFile(
            token = athlete.token,
            trainingId = newUuid()
        )
        assertApiError(
            response = missingFile,
            expectedStatus = HttpStatusCode.NotFound,
            expectedCode = ApiErrorCodes.NOT_FOUND
        )
    }

    @Test
    fun `push body over configured limit returns payload too large`() = runServer(
        dataDir = tempDir(),
        maxPushBytes = 128L,
    ) { client ->
        val athlete = client.register("athlete")
        val bigBody = """{"athletes":[],"weights":[],"trainings":[],"pad":"${"x".repeat(400)}"}"""

        val response = client.post("/api/v1/sync/push") {
            bearerAuth(athlete.token)
            setBody(TextContent(bigBody, ContentType.Application.Json))
        }

        assertApiError(
            response = response,
            expectedStatus = HttpStatusCode.PayloadTooLarge,
            expectedCode = ApiErrorCodes.PAYLOAD_TOO_LARGE
        )
        assertEquals(
            expected = true,
            actual = response.headers[HttpHeaders.ContentType]?.startsWith("application/json")
        )
    }
}
