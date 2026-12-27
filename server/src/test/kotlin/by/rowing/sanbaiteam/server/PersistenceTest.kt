package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.auth.dto.AuthResponse
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.bearerAuth
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.rules.TemporaryFolder

internal class PersistenceTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun `accounts sessions data and files survive server restart`() {
        val dataDir: Path = tempFolder.newFolder("persistent").toPath()
        val athleteId = newUuid()
        val trainingId = newUuid()
        val fileBytes = byteArrayOf(9, 8, 7, 6)
        lateinit var auth: AuthResponse
        var revision = 0L

        runServer(dataDir) { client ->
            auth = client.register("athlete")
            val pushed = client.push(
                auth.token,
                SyncPushRequest(
                    athletes = listOf(athleteDto(id = athleteId)),
                    weights = listOf(weightDto(athleteId = athleteId)),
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
            revision = pushed.revision
        }

        runServer(dataDir) { client ->
            val meResponse = client.get("/api/v1/me") {
                bearerAuth(auth.token)
            }
            meResponse.requireStatus(
                expected = HttpStatusCode.OK,
                context = "me after restart"
            )
            assertEquals(auth.me, meResponse.body<MeDto>())

            val relogin = client.login("athlete")
            assertEquals(
                expected = revision,
                actual = client.pull(
                    token = relogin.token,
                    since = 0L
                ).revision
            )

            val pulled = client.pull(
                token = auth.token,
                since = 0L
            )
            assertEquals(revision, pulled.revision)
            assertEquals(listOf(athleteId), pulled.athletes.map { it.id })
            assertEquals(1, pulled.weights.size)
            assertEquals(1, pulled.trainings.size)
            assertEquals(trainingId, pulled.trainings.single().id)

            val file = client.downloadFile(auth.token, trainingId)
            file.requireStatus(
                expected = HttpStatusCode.OK,
                context = "file after restart"
            )
            assertContentEquals(fileBytes, file.bodyAsBytes())

            val pushedAfterRestart = client.push(
                token = auth.token,
                request = SyncPushRequest(
                    weights = listOf(
                        weightDto(
                            athleteId = athleteId,
                            weightTenths = 800,
                        )
                    ),
                ),
            )
            assertEquals(revision + 1, pushedAfterRestart.revision)
        }

        runServer(dataDir) { client ->
            val pulled = client.pull(
                token = auth.token,
                since = revision
            )
            assertEquals(revision + 1, pulled.revision)
            assertEquals(1, pulled.weights.size)
            assertEquals(800, pulled.weights.single().weightTenths)
        }
    }
}