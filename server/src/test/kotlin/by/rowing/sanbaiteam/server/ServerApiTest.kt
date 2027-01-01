package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal class ServerApiTest : ApiTestBase() {

    @Test
    fun `health endpoint answers ok`() = runServer(tempDir()) { client ->
        val response = client.get("/health")

        response.requireStatus(
            expected = HttpStatusCode.OK,
            context = "health"
        )
        assertEquals("""{"status":"ok"}""", response.bodyAsText())
    }

    @Test
    fun `register login me and logout flow`() = runServer(tempDir()) { client ->
        val auth = client.register("Ivan_01")

        assertEquals("ivan_01", auth.me.username)
        assertEquals(10, auth.me.inviteCode.length)
        assertTrue(auth.token.length >= 40)

        val unauthorized = client.get("/api/v1/me")
        assertApiError(
            response = unauthorized,
            expectedStatus = HttpStatusCode.Unauthorized,
            expectedCode = ApiErrorCodes.UNAUTHORIZED
        )

        val meResponse = client.get("/api/v1/me") { bearerAuth(auth.token) }
        meResponse.requireStatus(
            expected = HttpStatusCode.OK,
            context = "me"
        )
        assertEquals(auth.me, meResponse.body<MeDto>())

        val wrongPassword = client.postLogin(
            username = "ivan_01",
            password = "wrong-password"
        )
        assertApiError(
            response = wrongPassword,
            expectedStatus = HttpStatusCode.Unauthorized,
            expectedCode = ApiErrorCodes.INVALID_CREDENTIALS
        )

        val wrongUser = client.postLogin(
            username = "missing_user",
            password = TEST_PASSWORD
        )
        assertApiError(
            response = wrongUser,
            expectedStatus = HttpStatusCode.Unauthorized,
            expectedCode = ApiErrorCodes.INVALID_CREDENTIALS
        )

        val secondAuth = client.login("IVAN_01")
        assertNotEquals(auth.token, secondAuth.token)
        assertEquals(auth.me, secondAuth.me)

        val logout = client.post("/api/v1/auth/logout") { bearerAuth(auth.token) }
        logout.requireStatus(
            expected = HttpStatusCode.NoContent,
            context = "logout"
        )

        val afterLogout = client.get("/api/v1/me") { bearerAuth(auth.token) }
        assertApiError(
            response = afterLogout,
            expectedStatus = HttpStatusCode.Unauthorized,
            expectedCode = ApiErrorCodes.UNAUTHORIZED
        )

        val secondMe = client.get("/api/v1/me") { bearerAuth(secondAuth.token) }
        secondMe.requireStatus(
            expected = HttpStatusCode.OK,
            context = "second session"
        )

        val repeatedLogout = client.post("/api/v1/auth/logout") { bearerAuth(auth.token) }
        assertApiError(
            response = repeatedLogout,
            expectedStatus = HttpStatusCode.Unauthorized,
            expectedCode = ApiErrorCodes.UNAUTHORIZED
        )
    }

    @Test
    fun `register validates credentials and rejects duplicate usernames`() = runServer(tempDir()) { client ->
        assertApiError(
            response = client.postRegister(
                username = "ab",
                password = TEST_PASSWORD
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )
        assertApiError(
            response = client.postRegister(
                username = "bad name",
                password = TEST_PASSWORD
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )
        assertApiError(
            response = client.postRegister(
                username = "valid_user",
                password = "1234567"
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )
        assertApiError(
            response = client.postRegister(
                username = "valid_user",
                password = "x".repeat(73)
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )
        assertApiError(
            response = client.postRegister(
                username = "valid_user",
                password = "я".repeat(37)
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )

        val first = client.register(username = "Alice")
        assertNotNull(first.token)

        assertApiError(
            response = client.postRegister(
                username = "ALICE",
                password = TEST_PASSWORD
            ),
            expectedStatus = HttpStatusCode.Conflict,
            expectedCode = ApiErrorCodes.USERNAME_TAKEN,
        )
    }

    @Test
    fun `link flow validates codes and is idempotent`() = runServer(tempDir()) { client ->
        val trainer = client.register(username = "trainer")
        val athlete = client.register(username = "athlete")

        assertApiError(
            response = client.postLink(
                token = athlete.token,
                inviteCode = athlete.me.inviteCode
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.OWN_INVITE_CODE,
        )
        assertApiError(
            response = client.postLink(
                token = athlete.token,
                inviteCode = "ZZZZZZZZZZ"
            ),
            expectedStatus = HttpStatusCode.NotFound,
            expectedCode = ApiErrorCodes.INVITE_NOT_FOUND,
        )
        assertApiError(
            response = client.postLink(
                token = athlete.token,
                inviteCode = "   "
            ),
            expectedStatus = HttpStatusCode.BadRequest,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )

        val code = trainer.me.inviteCode
        val formattedCode = "-${code.lowercase().chunked(5).joinToString("-")}-"
        val linked = client.link(
            token = athlete.token,
            inviteCode = formattedCode
        )
        assertEquals(trainer.me.username, linked.trainerUsername)
        assertEquals(false, linked.alreadyLinked)

        val repeated = client.link(
            token = athlete.token,
            inviteCode = code
        )
        assertEquals(trainer.me.username, repeated.trainerUsername)
        assertEquals(true, repeated.alreadyLinked)

        val secondAthlete = client.register("second_athlete")
        val secondLinked = client.link(
            token = secondAthlete.token,
            inviteCode = code
        )
        assertEquals(false, secondLinked.alreadyLinked)
    }

    @Test
    fun `auth endpoints enforce rate limits and send no-store`() = runServer(
        dataDir = tempDir(),
        rateLimit = RateLimitConfig(
            maxRequests = 2,
            windowMillis = 60_000L
        ),
    ) { client ->
        val first = client.postLogin(
            username = "missing_user",
            password = "wrong-password"
        )
        first.requireStatus(
            expected = HttpStatusCode.Unauthorized,
            context = "first login"
        )
        assertEquals("no-store", first.headers[HttpHeaders.CacheControl])

        client.postLogin(
            username = "missing_user",
            password = "wrong-password"
        ).requireStatus(
            expected = HttpStatusCode.Unauthorized,
            context = "second login"
        )

        val limited = client.postLogin(
            username = "missing_user",
            password = "wrong-password"
        )
        assertApiError(
            response = limited,
            expectedStatus = HttpStatusCode.TooManyRequests,
            expectedCode = ApiErrorCodes.TOO_MANY_REQUESTS,
        )
        assertEquals("no-store", limited.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun `unknown route and method return json api errors`() = runServer(tempDir()) { client ->
        assertApiError(
            response = client.get("/api/v1/unknown"),
            expectedStatus = HttpStatusCode.NotFound,
            expectedCode = ApiErrorCodes.NOT_FOUND,
        )
        assertApiError(
            response = client.post("/api/v1/me"),
            expectedStatus = HttpStatusCode.MethodNotAllowed,
            expectedCode = ApiErrorCodes.INVALID_REQUEST,
        )
    }
}
