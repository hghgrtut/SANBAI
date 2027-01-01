package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.sync.api.ApiError
import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.SyncJson
import by.rowing.sanbaiteam.sync.api.auth.dto.AuthResponse
import by.rowing.sanbaiteam.sync.api.auth.dto.LoginRequest
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import by.rowing.sanbaiteam.sync.api.auth.dto.RegisterRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPullResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException

@AllowDetektPublic
class KtorSyncGateway(
    private val client: HttpClient = createSyncHttpClient(),
    private val serverUrlProvider: () -> String,
) : SyncGateway {

    override suspend fun register(request: RegisterRequest): AuthResponse = call {
        client.post("${baseUrl()}/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
    }

    override suspend fun login(request: LoginRequest): AuthResponse = call {
        client.post("${baseUrl()}/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
    }

    override suspend fun logout(token: String) {
        withGatewayErrors {
            val response = client.post("${baseUrl()}/api/v1/auth/logout") {
                bearer(token)
            }
            ensureSuccess(response)
        }
    }

    override suspend fun me(token: String): MeDto = call {
        client.get("${baseUrl()}/api/v1/me") { bearer(token) }
    }

    override suspend fun link(
        token: String,
        request: LinkRequest,
    ): LinkResponse = call {
        client.post("${baseUrl()}/api/v1/links") {
            bearer(token)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
    }

    override suspend fun push(
        token: String,
        request: SyncPushRequest,
    ): SyncPushResponse = call {
        client.post("${baseUrl()}/api/v1/sync/push") {
            bearer(token)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
    }

    override suspend fun pull(
        token: String,
        since: Long,
    ): SyncPullResponse = call {
        client.get("${baseUrl()}/api/v1/sync/pull") {
            bearer(token)
            parameter("since", since)
        }
    }

    override suspend fun downloadFile(
        token: String,
        trainingId: String,
    ): ByteArray = withGatewayErrors {
        val response = client.get("${baseUrl()}/api/v1/files/$trainingId") {
            bearer(token)
        }
        ensureSuccess(response)
        response.readRawBytes()
    }

    private fun baseUrl(): String = serverUrlProvider().trim().trimEnd('/')

    private fun io.ktor.client.request.HttpRequestBuilder.bearer(token: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    private suspend inline fun <reified T> call(crossinline block: suspend () -> HttpResponse): T =
        withGatewayErrors {
            val response = block()
            ensureSuccess(response)
            response.body()
        }

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.isSuccess()) return
        val code = runCatching {
            SyncJson.decodeFromString(ApiError.serializer(), response.bodyAsText()).error
        }.getOrNull()
        throw mapError(
            status = response.status,
            code = code,
        )
    }

    private suspend inline fun <T> withGatewayErrors(crossinline block: suspend () -> T): T = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: SyncException) {
        throw error
    } catch (error: Throwable) {
        throw SyncException(
            kind = SyncErrorKind.NETWORK,
            cause = error,
        )
    }

    private fun mapError(
        status: HttpStatusCode,
        code: String?,
    ): SyncException = SyncException(
        kind = when (code) {
            ApiErrorCodes.INVALID_CREDENTIALS -> SyncErrorKind.INVALID_CREDENTIALS
            ApiErrorCodes.UNAUTHORIZED -> SyncErrorKind.UNAUTHORIZED
            ApiErrorCodes.FORBIDDEN -> SyncErrorKind.FORBIDDEN
            ApiErrorCodes.NOT_FOUND -> SyncErrorKind.NOT_FOUND
            ApiErrorCodes.USERNAME_TAKEN -> SyncErrorKind.USERNAME_TAKEN
            ApiErrorCodes.INVITE_NOT_FOUND -> SyncErrorKind.INVITE_NOT_FOUND
            ApiErrorCodes.OWN_INVITE_CODE -> SyncErrorKind.OWN_INVITE_CODE
            ApiErrorCodes.INVALID_BASE64 -> SyncErrorKind.INVALID_BASE64
            ApiErrorCodes.UNKNOWN_ATHLETE -> SyncErrorKind.UNKNOWN_ATHLETE
            ApiErrorCodes.PAYLOAD_TOO_LARGE -> SyncErrorKind.PAYLOAD_TOO_LARGE
            ApiErrorCodes.TOO_MANY_REQUESTS -> SyncErrorKind.TOO_MANY_REQUESTS
            ApiErrorCodes.INVALID_REQUEST -> SyncErrorKind.INVALID_REQUEST
            else -> when {
                status == HttpStatusCode.Unauthorized -> SyncErrorKind.UNAUTHORIZED
                status == HttpStatusCode.Forbidden -> SyncErrorKind.FORBIDDEN
                status == HttpStatusCode.NotFound -> SyncErrorKind.NOT_FOUND
                status.value >= HTTP_SERVER_ERROR -> SyncErrorKind.SERVER_ERROR
                else -> SyncErrorKind.UNKNOWN
            }
        },
        serverCode = code,
    )

    companion object {

        private const val HTTP_SERVER_ERROR = 500

        fun createSyncHttpClient(): HttpClient = HttpClient {
            install(ContentNegotiation) {
                json(SyncJson)
            }
        }
    }
}
