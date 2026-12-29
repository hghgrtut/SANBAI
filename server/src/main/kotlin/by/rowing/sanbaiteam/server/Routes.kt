package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.server.auth.AuthService
import by.rowing.sanbaiteam.server.auth.AuthenticatedUser
import by.rowing.sanbaiteam.server.links.LinkService
import by.rowing.sanbaiteam.server.sync.SyncService
import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.auth.dto.LoginRequest
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import by.rowing.sanbaiteam.sync.api.auth.dto.RegisterRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException

private const val BEARER_PREFIX = "Bearer "
private const val HEALTH_RESPONSE = """{"status":"ok"}"""
private const val ROUTE_HEALTH = "/health"
private const val ROUTE_API_V1 = "/api/v1"
private const val HEADER_AUTHORIZATION = "Authorization"
private const val PARAM_TRAINING_ID = "trainingId"
private const val QUERY_SINCE = "since"
private const val NO_STORE = "no-store"

private data class AuthContext(
    val user: AuthenticatedUser,
    val token: String,
)

private val NoStorePlugin = createRouteScopedPlugin("NoStore") {
    onCall { call ->
        call.response.header(
            name = HttpHeaders.CacheControl,
            value = NO_STORE
        )
    }
}

internal fun Application.configureRoutes(
    authService: AuthService,
    linkService: LinkService,
    syncService: SyncService,
    rateLimiter: RateLimiter,
) {
    routing {
        install(NoStorePlugin)
        get(ROUTE_HEALTH) {
            call.respondText(
                text = HEALTH_RESPONSE,
                contentType = ContentType.Application.Json,
                status = HttpStatusCode.OK,
            )
        }
        route(ROUTE_API_V1) {
            configureAuthRoutes(authService, rateLimiter)
            configureLinkRoutes(authService, linkService, rateLimiter)
            configureSyncRoutes(authService, syncService)
        }
    }
}

private fun io.ktor.server.routing.Route.configureAuthRoutes(
    authService: AuthService,
    rateLimiter: RateLimiter,
) {
    post("/auth/register") {
        val request = call.receiveJson<RegisterRequest>()
        rateLimiter.checkRegister(
            remoteAddress = call.request.origin.remoteAddress,
            username = request.username,
        )
        val response = authService.register(
            username = request.username,
            password = request.password,
        )
        call.respond(
            status = HttpStatusCode.Created,
            message = response,
        )
    }
    post("/auth/login") {
        val request = call.receiveJson<LoginRequest>()
        rateLimiter.checkLogin(
            remoteAddress = call.request.origin.remoteAddress,
            username = request.username,
        )
        val response = authService.login(
            username = request.username,
            password = request.password,
        )
        call.respond(response)
    }
    post("/auth/logout") {
        val auth = call.authenticate(authService)
        authService.logout(auth.token)
        call.respondText(
            text = "",
            status = HttpStatusCode.NoContent,
        )
    }
    get("/me") {
        val auth = call.authenticate(authService)
        call.respond(auth.user.toMeDto())
    }
}

private fun io.ktor.server.routing.Route.configureLinkRoutes(
    authService: AuthService,
    linkService: LinkService,
    rateLimiter: RateLimiter,
) {
    post("/links") {
        val auth = call.authenticate(authService)
        rateLimiter.checkLink(userId = auth.user.id)
        val request = call.receiveJson<LinkRequest>()
        val response = linkService.linkByInviteCode(
            user = auth.user,
            inviteCode = request.inviteCode,
        )
        call.respond(response)
    }
}

private fun io.ktor.server.routing.Route.configureSyncRoutes(
    authService: AuthService,
    syncService: SyncService,
) {
    post("/sync/push") {
        val auth = call.authenticate(authService)
        val request = call.receiveJson<SyncPushRequest>()
        val response = syncService.push(
            user = auth.user,
            request = request,
        )
        call.respond(response)
    }
    get("/sync/pull") {
        val auth = call.authenticate(authService)
        val since = parseSince(call)
        val response = syncService.pull(
            user = auth.user,
            since = since,
        )
        call.respond(response)
    }
    get("/files/{$PARAM_TRAINING_ID}") {
        val auth = call.authenticate(authService)
        val trainingId = call.parameters[PARAM_TRAINING_ID].orEmpty()
        val file = syncService.findFile(
            user = auth.user,
            trainingId = trainingId,
        )
            ?: throw ApiException(
                status = HttpStatusCode.NotFound,
                code = ApiErrorCodes.NOT_FOUND,
                message = "File not found",
            )
        call.respondFile(file.toFile())
    }
}

private suspend inline fun <reified T : Any> ApplicationCall.receiveJson(): T =
    try {
        receive<T>()
    } catch (error: CancellationException) {
        throw error
    } catch (_: PayloadTooLargeException) {
        throw payloadTooLarge()
    } catch (error: Exception) {
        if (error.hasCause<PayloadTooLargeException>()) throw payloadTooLarge()
        throw ApiException(
            status = HttpStatusCode.BadRequest,
            code = ApiErrorCodes.INVALID_REQUEST,
            message = "Malformed request body",
        )
    }

private fun payloadTooLarge(): ApiException = ApiException(
    status = HttpStatusCode.PayloadTooLarge,
    code = ApiErrorCodes.PAYLOAD_TOO_LARGE,
    message = "Request body is too large",
)

private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        if (current is T) {
            return true
        }
        current = current.cause
    }
    return false
}

private suspend fun ApplicationCall.authenticate(authService: AuthService): AuthContext {
    val token = bearerToken() ?: throw ApiException(
        status = HttpStatusCode.Unauthorized,
        code = ApiErrorCodes.UNAUTHORIZED,
        message = "Authentication required",
    )
    return AuthContext(
        user = authService.authenticate(token),
        token = token,
    )
}

private fun ApplicationCall.bearerToken(): String? {
    val header = request.headers[HEADER_AUTHORIZATION] ?: return null
    if (!header.startsWith(BEARER_PREFIX, ignoreCase = true)) return null
    return header.substring(BEARER_PREFIX.length).trim().takeIf { it.isNotEmpty() }
}

private fun parseSince(call: ApplicationCall): Long {
    val raw = call.request.queryParameters[QUERY_SINCE] ?: return 0L
    return raw.toLongOrNull()?.coerceAtLeast(0L) ?: throw ApiException(
        status = HttpStatusCode.BadRequest,
        code = ApiErrorCodes.INVALID_REQUEST,
        message = "Query parameter 'since' must be a number",
    )
}

private fun AuthenticatedUser.toMeDto(): MeDto = MeDto(
    userId = id,
    username = username,
    inviteCode = inviteCode,
)