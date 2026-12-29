package by.rowing.sanbaiteam.sync.api

import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.sync.dto.PieceDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPullResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class SyncApiSerializationTest {

    @Test
    fun `push request round trip preserves fields`() {
        val athleteId = "11111111-1111-4111-8111-111111111111"
        val trainingId = "22222222-2222-4222-8222-222222222222"
        val request = SyncPushRequest(
            athletes = listOf(
                AthleteDto(
                    id = athleteId,
                    name = "Иван",
                    dateOfBirthMillis = 1_000L,
                    isMale = true,
                    speedCoachSerial = "SC-1",
                )
            ),
            weights = listOf(
                WeightDto(
                    athleteId = athleteId,
                    dateMillis = 2_000L,
                    weightTenths = 755,
                )
            ),
            trainings = listOf(
                TrainingDto(
                    id = trainingId,
                    dateMillis = 3_000L,
                    type = "SINGLE",
                    pieces = listOf(
                        PieceDto(
                            athleteId = athleteId,
                            order = 0,
                            distanceMeters = 2000,
                            timeMillis = 420_000L,
                            strokeRate = 32.0,
                            lactate = 4.5,
                        )
                    ),
                    sourceFileExtension = "fit",
                    sourceFileBase64 = "AQID",
                )
            ),
        )

        val encoded = SyncJson.encodeToString(SyncPushRequest.serializer(), request)
        val decoded = SyncJson.decodeFromString(SyncPushRequest.serializer(), encoded)

        assertEquals(request, decoded)
    }

    @Test
    fun `pull response omits nulls and base64 in regular fields`() {
        val response = SyncPullResponse(
            revision = 7L,
            athletes = listOf(
                AthleteDto(
                    id = "11111111-1111-4111-8111-111111111111",
                    ownerAccountId = "owner",
                    name = "Иван",
                    dateOfBirthMillis = 1_000L,
                    isMale = true,
                )
            ),
            trainings = listOf(
                TrainingDto(
                    id = "22222222-2222-4222-8222-222222222222",
                    ownerAccountId = "owner",
                    dateMillis = 3_000L,
                    type = "SINGLE",
                    sourceFileExtension = "fit",
                    sourceFileSha256 = "abc",
                    sourceFileSizeBytes = 3L,
                )
            ),
        )

        val encoded = SyncJson.encodeToString(SyncPullResponse.serializer(), response)

        assertTrue(encoded.contains("\"revision\":7"))
        assertFalse(encoded.contains("sourceFileBase64"))
        assertFalse(encoded.contains("speedCoachSerial"))
        assertFalse(encoded.contains("null"))
        assertEquals(response, SyncJson.decodeFromString(SyncPullResponse.serializer(), encoded))
    }

    @Test
    fun `unknown fields from newer server are ignored`() {
        val json = """
            {
              "revision": 3,
              "futureField": "ignored",
              "athletes": [
                {
                  "id": "11111111-1111-4111-8111-111111111111",
                  "name": "Иван",
                  "dateOfBirthMillis": 1000,
                  "isMale": true,
                  "futureAthleteField": 42
                }
              ]
            }
        """.trimIndent()

        val decoded = SyncJson.decodeFromString(SyncPullResponse.serializer(), json)

        assertEquals(3L, decoded.revision)
        assertEquals(1, decoded.athletes.size)
        assertEquals("Иван", decoded.athletes.single().name)
    }

    @Test
    fun `api error decodes without message`() {
        val error = ApiErrorCodes.NOT_FOUND
        val decoded = SyncJson.decodeFromString(
            ApiError.serializer(),
            """{"error":"$error"}""",
        )

        assertEquals(error, decoded.error)
        assertEquals(null, decoded.message)
    }
}