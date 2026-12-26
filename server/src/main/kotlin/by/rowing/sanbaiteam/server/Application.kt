package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.server.auth.AuthService
import by.rowing.sanbaiteam.server.auth.PasswordHasher
import by.rowing.sanbaiteam.server.db.Database
import by.rowing.sanbaiteam.server.files.FileStorage
import by.rowing.sanbaiteam.server.links.LinkService
import by.rowing.sanbaiteam.server.sync.SyncService
import by.rowing.sanbaiteam.sync.api.SyncJson
import by.rowing.sanbaiteam.sync.api.ApiError
import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond

private const val DATABASE_FILE_NAME = "sanbai.db"
private const val FILES_DIR_NAME = "files"

@AllowDetektPublic
fun Application.configureServer(config: ServerConfig) {
    val applicationLog = log
    val database = Database.open(config.dataDir.resolve(DATABASE_FILE_NAME))
    val fileStorage = FileStorage(config.dataDir.resolve(FILES_DIR_NAME))
    val authService = AuthService(
        database = database,
        passwordHasher = PasswordHasher(config.bcryptCost),
    )
    val linkService = LinkService(database = database)
    val syncService = SyncService(
        database = database,
        fileStorage = fileStorage,
    )

    install(ContentNegotiation) {
        json(SyncJson)
    }
    install(RequestBodyLimit) {
        bodyLimit { config.maxPushBytes }
    }
    install(StatusPages) {
        exception<ApiException> { call, cause ->
            call.respond(
                status = cause.status,
                message = ApiError(
                    error = cause.code,
                    message = cause.message,
                ),
            )
        }
        exception<PayloadTooLargeException> { call, _ ->
            call.respond(
                status = HttpStatusCode.PayloadTooLarge,
                message = ApiError(
                    error = ApiErrorCodes.PAYLOAD_TOO_LARGE,
                    message = "Request body is too large",
                ),
            )
        }
        exception<Throwable> { call, cause ->
            applicationLog.error("Unhandled error", cause)
            call.respond(
                status = HttpStatusCode.InternalServerError,
                message = ApiError(
                    error = ApiErrorCodes.INTERNAL,
                    message = "Internal server error",
                ),
            )
        }
    }

    environment.monitor.subscribe(ApplicationStopped) {
        database.close()
    }

    configureRoutes(
        authService = authService,
        linkService = linkService,
        syncService = syncService,
    )
}