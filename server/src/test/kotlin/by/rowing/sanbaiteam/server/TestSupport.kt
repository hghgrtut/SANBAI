package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.SyncJson
import by.rowing.sanbaiteam.sync.api.ApiError
import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.auth.dto.AuthResponse
import by.rowing.sanbaiteam.sync.api.link.dto.LinkRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkResponse
import by.rowing.sanbaiteam.sync.api.auth.dto.LoginRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.PieceDto
import by.rowing.sanbaiteam.sync.api.auth.dto.RegisterRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPullResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

internal const val TEST_PASSWORD = "correct-horse"
internal const val TEST_MAX_PUSH_BYTES = 32L * 1024L * 1024L

internal fun testConfig(
    dataDir: Path,
    maxPushBytes: Long = TEST_MAX_PUSH_BYTES,
): ServerConfig = ServerConfig(
    dataDir = dataDir,
    maxPushBytes = maxPushBytes,
    bcryptCost = 4,
    rateLimit = RateLimitConfig(maxRequests = 1_000),
)

internal fun runServer(
    dataDir: Path,
    maxPushBytes: Long = TEST_MAX_PUSH_BYTES,
    rateLimit: RateLimitConfig = RateLimitConfig(maxRequests = 1_000),
    block: suspend ApplicationTestBuilder.(HttpClient) -> Unit,
) = testApplication {
    application {
        configureServer(
            testConfig(
                dataDir = dataDir,
                maxPushBytes = maxPushBytes,
            ).copy(rateLimit = rateLimit)
        )
    }
    block(
        createClient {
            install(ContentNegotiation) { json(SyncJson) }
        }
    )
}

internal fun newUuid(): String = UUID.randomUUID().toString()

internal fun athleteDto(
    id: String,
    name: String = "Иван",
    dateOfBirthMillis: Long = 946_684_800_000L,
    isMale: Boolean = true,
    speedCoachSerial: String? = "SC-1",
): AthleteDto = AthleteDto(
    id = id,
    name = name,
    dateOfBirthMillis = dateOfBirthMillis,
    isMale = isMale,
    speedCoachSerial = speedCoachSerial,
)

internal fun weightDto(
    athleteId: String,
    dateMillis: Long = 1_700_000_000_000L,
    weightTenths: Int = 755,
): WeightDto = WeightDto(
    athleteId = athleteId,
    dateMillis = dateMillis,
    weightTenths = weightTenths,
)

internal fun pieceDto(
    athleteId: String,
    order: Int = 0,
    distanceMeters: Int = 2000,
    timeMillis: Long = 420_000L,
    strokeRate: Double = 32.0,
    averageHeartRate: Int? = 150,
    maxHeartRate: Int? = 175,
    recoveryHeartRate: Int? = 120,
    lactate: Double? = 4.5,
    sourceFileIndex: Int? = 1,
    sourceIntervalIndex: Int? = 2,
): PieceDto = PieceDto(
    athleteId = athleteId,
    order = order,
    distanceMeters = distanceMeters,
    timeMillis = timeMillis,
    strokeRate = strokeRate,
    averageHeartRate = averageHeartRate,
    maxHeartRate = maxHeartRate,
    recoveryHeartRate = recoveryHeartRate,
    lactate = lactate,
    sourceFileIndex = sourceFileIndex,
    sourceIntervalIndex = sourceIntervalIndex,
)

internal fun trainingDto(
    id: String,
    pieces: List<PieceDto> = emptyList(),
    dateMillis: Long = 1_700_000_100_000L,
    type: String = "SINGLE",
    sourceFileExtension: String? = null,
    sourceFileBase64: String? = null,
    sourceFileSha256: String? = null,
    sourceFileSizeBytes: Long? = null,
): TrainingDto = TrainingDto(
    id = id,
    dateMillis = dateMillis,
    type = type,
    pieces = pieces,
    sourceFileExtension = sourceFileExtension,
    sourceFileBase64 = sourceFileBase64,
    sourceFileSha256 = sourceFileSha256,
    sourceFileSizeBytes = sourceFileSizeBytes,
)

internal fun base64Of(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

internal suspend fun HttpResponse.requireStatus(
    expected: HttpStatusCode,
    context: String = "request",
) {
    if (status != expected) {
        val body = try {
            bodyAsText()
        } catch (_: Exception) {
            "<unreadable body>"
        }
        fail("$context: expected $expected but got $status: $body")
    }
}

internal suspend fun HttpClient.postRegister(
    username: String,
    password: String,
): HttpResponse = post("/api/v1/auth/register") {
    contentType(ContentType.Application.Json)
    setBody(
        RegisterRequest(
            username = username,
            password = password,
        )
    )
}

internal suspend fun HttpClient.register(
    username: String,
    password: String = TEST_PASSWORD,
): AuthResponse {
    val response = postRegister(
        username = username,
        password = password,
    )
    response.requireStatus(HttpStatusCode.Created, "register $username")
    return response.body()
}

internal suspend fun HttpClient.postLogin(
    username: String,
    password: String,
): HttpResponse = post("/api/v1/auth/login") {
    contentType(ContentType.Application.Json)
    setBody(
        LoginRequest(
            username = username,
            password = password,
        )
    )
}

internal suspend fun HttpClient.login(
    username: String,
    password: String = TEST_PASSWORD,
): AuthResponse {
    val response = postLogin(
        username = username,
        password = password,
    )
    response.requireStatus(HttpStatusCode.OK, "login $username")
    return response.body()
}

internal suspend fun HttpClient.postLink(
    token: String,
    inviteCode: String,
): HttpResponse = post("/api/v1/links") {
    bearerAuth(token)
    contentType(ContentType.Application.Json)
    setBody(LinkRequest(inviteCode = inviteCode))
}

internal suspend fun HttpClient.link(
    token: String,
    inviteCode: String,
): LinkResponse {
    val response = postLink(
        token = token,
        inviteCode = inviteCode,
    )
    response.requireStatus(HttpStatusCode.OK, "link")
    return response.body()
}

internal suspend fun HttpClient.push(
    token: String,
    request: SyncPushRequest,
): SyncPushResponse {
    val response = postSyncPush(
        token = token,
        request = request,
    )
    response.requireStatus(HttpStatusCode.OK, "push")
    return response.body()
}

internal suspend fun HttpClient.postSyncPush(
    token: String,
    request: SyncPushRequest,
): HttpResponse = post("/api/v1/sync/push") {
    bearerAuth(token)
    contentType(ContentType.Application.Json)
    setBody(request)
}

internal suspend fun HttpClient.pull(
    token: String,
    since: Long = 0L,
): SyncPullResponse {
    val response = get("/api/v1/sync/pull") {
        bearerAuth(token)
        parameter("since", since)
    }
    response.requireStatus(HttpStatusCode.OK, "pull")
    return response.body()
}

internal suspend fun HttpClient.downloadFile(
    token: String,
    trainingId: String,
): HttpResponse = get("/api/v1/files/$trainingId") {
    bearerAuth(token)
}

internal suspend fun assertApiError(
    response: HttpResponse,
    expectedStatus: HttpStatusCode,
    expectedCode: String,
) {
    response.requireStatus(expectedStatus, "api error")
    val error = response.body<ApiError>()
    assertEquals(expectedCode, error.error)
    assertTrue(!error.message.isNullOrBlank())
}