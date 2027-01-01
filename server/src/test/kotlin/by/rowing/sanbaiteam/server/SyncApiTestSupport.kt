package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent

internal suspend fun HttpClient.pushLwwBaseline(
    token: String,
    athleteId: String,
    trainingId: String,
    weightDate: Long,
    fileBytes: ByteArray,
) {
    push(
        token = token,
        request = SyncPushRequest(
            athletes = listOf(
                athleteDto(
                    id = athleteId,
                    name = "Старое имя",
                )
            ),
            weights = listOf(
                weightDto(
                    athleteId = athleteId,
                    dateMillis = weightDate,
                    weightTenths = 700,
                )
            ),
            trainings = listOf(
                trainingDto(
                    id = trainingId,
                    pieces = listOf(
                        pieceDto(
                            athleteId = athleteId,
                            order = 0,
                        ),
                        pieceDto(
                            athleteId = athleteId,
                            order = 1,
                        ),
                    ),
                    sourceFileExtension = "fit",
                    sourceFileBase64 = base64Of(fileBytes),
                )
            ),
        ),
    )
}

internal suspend fun HttpClient.pushLwwUpdate(
    token: String,
    athleteId: String,
    trainingId: String,
    weightDate: Long,
): Long = push(
    token = token,
    request = SyncPushRequest(
        athletes = listOf(
            athleteDto(
                id = athleteId,
                name = "Новое имя",
            )
        ),
        weights = listOf(
            weightDto(
                athleteId = athleteId,
                dateMillis = weightDate,
                weightTenths = 720,
            )
        ),
        trainings = listOf(
            trainingDto(
                id = trainingId,
                dateMillis = 1_800_000_000_000L,
                type = "DOUBLE",
                pieces = listOf(
                    pieceDto(
                        athleteId = athleteId,
                        order = 5,
                        distanceMeters = 500,
                    ),
                ),
            )
        ),
    ),
).revision

internal suspend fun HttpClient.pushInitialRows(
    token: String,
    athleteId: String,
    trainingId: String,
): Long = push(
    token = token,
    request = SyncPushRequest(
        athletes = listOf(athleteDto(id = athleteId)),
        trainings = listOf(trainingDto(id = trainingId)),
    ),
).revision

internal suspend fun HttpClient.pushWeightUpdate(
    token: String,
    athleteId: String,
    weightDate: Long,
    weightTenths: Int,
): Long = push(
    token = token,
    request = SyncPushRequest(
        weights = listOf(
            weightDto(
                athleteId = athleteId,
                dateMillis = weightDate,
                weightTenths = weightTenths,
            )
        ),
    ),
).revision

internal suspend fun HttpClient.pushTrainingUpdate(
    token: String,
    trainingId: String,
    athleteId: String,
    timeMillis: Long,
): Long = push(
    token = token,
    request = SyncPushRequest(
        trainings = listOf(
            trainingDto(
                id = trainingId,
                pieces = listOf(
                    pieceDto(
                        athleteId = athleteId,
                        order = 0,
                        timeMillis = timeMillis,
                    )
                ),
            )
        ),
    ),
).revision

internal suspend fun HttpClient.assertInvalidPushesRejected(
    token: String,
    athleteId: String,
) {
    assertInvalidPushPayloadsRejected(token, athleteId)
    assertInvalidPushFilesRejected(token)
}

private suspend fun HttpClient.assertInvalidPushPayloadsRejected(
    token: String,
    athleteId: String,
) {
    assertPushRejected(
        token = token,
        request = SyncPushRequest(athletes = listOf(athleteDto(id = "not-a-uuid"))),
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    type = "  ",
                )
            )
        ),
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    type = "INTERVAL",
                )
            )
        ),
    )
    val blankNameAthlete = athleteDto(
        id = newUuid(),
        name = "  "
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(athletes = listOf(blankNameAthlete)),
    )
    val minusWeight = weightDto(
        athleteId = athleteId,
        weightTenths = -1
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(weights = listOf(minusWeight)),
    )
    val minusPiece = pieceDto(
        athleteId = athleteId,
        order = -1
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    pieces = listOf(minusPiece),
                )
            ),
        ),
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    pieces = listOf(
                        pieceDto(
                            athleteId = athleteId,
                            order = 0,
                        ),
                        pieceDto(
                            athleteId = athleteId,
                            order = 0,
                        ),
                    ),
                )
            ),
        ),
    )
}

private suspend fun HttpClient.assertInvalidPushFilesRejected(token: String) {
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    sourceFileExtension = "fit",
                    sourceFileBase64 = "%%%not-base64%%%",
                )
            ),
        ),
        expectedCode = ApiErrorCodes.INVALID_BASE64,
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    sourceFileBase64 = base64Of(byteArrayOf(1)),
                )
            ),
        ),
    )
    assertPushRejected(
        token = token,
        request = SyncPushRequest(
            trainings = listOf(
                trainingDto(
                    id = newUuid(),
                    sourceFileExtension = "f!t",
                    sourceFileBase64 = base64Of(byteArrayOf(1)),
                )
            ),
        ),
    )
    val malformed = post("/api/v1/sync/push") {
        bearerAuth(token)
        setBody(TextContent("{not-json", ContentType.Application.Json))
    }
    assertApiError(
        response = malformed,
        expectedStatus = HttpStatusCode.BadRequest,
        expectedCode = ApiErrorCodes.INVALID_REQUEST,
    )
}

private suspend fun HttpClient.assertPushRejected(
    token: String,
    request: SyncPushRequest,
    expectedCode: String = ApiErrorCodes.INVALID_REQUEST,
) {
    val response = postSyncPush(
        token = token,
        request = request,
    )
    assertApiError(
        response = response,
        expectedStatus = HttpStatusCode.BadRequest,
        expectedCode = expectedCode,
    )
}
