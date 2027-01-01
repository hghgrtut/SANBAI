package by.rowing.sanbaiteam.server.sync

import by.rowing.sanbaiteam.server.ApiException
import by.rowing.sanbaiteam.server.Hashing
import by.rowing.sanbaiteam.server.auth.AuthenticatedUser
import by.rowing.sanbaiteam.server.db.Database
import by.rowing.sanbaiteam.server.db.RevisionStore
import by.rowing.sanbaiteam.server.files.FileStorage
import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import by.rowing.sanbaiteam.sync.api.sync.SyncTrainingType
import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.sync.dto.PieceDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPullResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.Types
import java.util.Base64

private data class TrainingState(
    val ownerId: String,
    val fileExtension: String?,
    val fileSha256: String?,
    val fileSizeBytes: Long?,
)

private data class StoredFile(
    val extension: String,
    val sha256: String,
    val sizeBytes: Long,
)

internal class SyncService(
    private val database: Database,
    private val fileStorage: FileStorage,
) {

    suspend fun push(
        user: AuthenticatedUser,
        request: SyncPushRequest,
    ): SyncPushResponse {
        val preparedFiles = request.trainings.map { training -> prepareFile(training = training) }
        return database.transaction { connection ->
            if (request.athletes.isEmpty() && request.weights.isEmpty() && request.trainings.isEmpty()) {
                return@transaction SyncPushResponse(revision = RevisionStore.current(connection))
            }
            val revision = RevisionStore.next(connection)
            request.athletes.forEach { athlete ->
                upsertAthlete(
                    connection = connection,
                    ownerId = user.id,
                    revision = revision,
                    athlete = athlete,
                )
            }
            request.weights.forEach { weight ->
                upsertWeight(
                    connection = connection,
                    ownerId = user.id,
                    revision = revision,
                    weight = weight,
                )
            }
            request.trainings.forEachIndexed { index, training ->
                upsertTraining(
                    connection = connection,
                    ownerId = user.id,
                    revision = revision,
                    training = training,
                    newFile = preparedFiles[index],
                )
            }
            SyncPushResponse(revision = revision)
        }
    }

    suspend fun pull(
        user: AuthenticatedUser,
        since: Long,
    ): SyncPullResponse =
        database.read { connection ->
            val cursor = since.coerceAtLeast(0L)
            val currentRevision = RevisionStore.current(connection)
            val upperBound = resolvePullUpperBound(
                connection = connection,
                userId = user.id,
                since = cursor,
                currentRevision = currentRevision,
            )
            val athletes = queryAthletes(
                connection = connection,
                userId = user.id,
                since = cursor,
                upToRevision = upperBound,
            )
            val weights = queryWeights(
                connection = connection,
                userId = user.id,
                since = cursor,
                upToRevision = upperBound,
            )
            val trainings = queryTrainings(
                connection = connection,
                userId = user.id,
                since = cursor,
                upToRevision = upperBound,
            )
            SyncPullResponse(
                revision = upperBound,
                athletes = athletes,
                weights = weights,
                trainings = trainings,
            )
        }

    suspend fun findFile(
        user: AuthenticatedUser,
        trainingId: String,
    ): Path? {
        val normalizedId = trainingId.takeIf { UUID_PATTERN.matches(it) }?.lowercase() ?: return null
        return database.read { connection ->
            val sha256 = connection.prepareStatement(
                """
                SELECT t.$SOURCE_FILE_SHA256
                FROM trainings t
                WHERE t.id = ?
                  AND (
                      t.$OWNER_ID = ?
                      OR EXISTS (
                          SELECT 1
                          FROM access_links l
                          WHERE l.athlete_user_id = t.$OWNER_ID AND l.trainer_user_id = ?
                      )
                  )
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, normalizedId)
                statement.setString(2, user.id)
                statement.setString(3, user.id)
                statement.executeQuery().use { result ->
                    if (result.next()) result.getString(SOURCE_FILE_SHA256) else null
                }
            }
            sha256?.let {
                fileStorage.pathFor(sha256).takeIf { path -> Files.exists(path) }
            }
        }
    }

    private fun upsertAthlete(
        connection: Connection,
        ownerId: String,
        revision: Long,
        athlete: AthleteDto,
    ) {
        val athleteId = normalizeUuid(athlete.id, "athlete.id")
        if (athlete.name.isBlank() || athlete.name.length > MAX_NAME_LENGTH) {
            throw invalidRequest("Field 'athlete.name' must be 1..$MAX_NAME_LENGTH characters")
        }
        if ((athlete.speedCoachSerial?.length ?: 0) > MAX_SERIAL_LENGTH) {
            throw invalidRequest("Field 'athlete.speedCoachSerial' is too long")
        }
        val existingOwnerId = ownerOfAthlete(connection, athleteId)
        if (existingOwnerId == null) {
            connection.prepareStatement(
                """
                INSERT INTO athletes (
                    id, $OWNER_ID, name, date_of_birth_millis, is_male, speed_coach_serial, server_revision
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, athleteId)
                statement.setString(2, ownerId)
                statement.setString(3, athlete.name)
                statement.setLong(4, athlete.dateOfBirthMillis)
                statement.setInt(5, if (athlete.isMale) 1 else 0)
                statement.setString(6, athlete.speedCoachSerial)
                statement.setLong(7, revision)
                statement.executeUpdate()
            }
            return
        }
        if (existingOwnerId != ownerId) {
            throw forbidden(message = ATHLETE_BELONGS_TO_ANOTHER_ACCOUNT)
        }
        connection.prepareStatement(
            """
            UPDATE athletes
            SET name = ?, date_of_birth_millis = ?, is_male = ?, speed_coach_serial = ?, server_revision = ?
            WHERE id = ? AND $OWNER_ID = ?
            """.trimIndent()
        ).use { statement ->
            statement.setString(1, athlete.name)
            statement.setLong(2, athlete.dateOfBirthMillis)
            statement.setInt(3, if (athlete.isMale) 1 else 0)
            statement.setString(4, athlete.speedCoachSerial)
            statement.setLong(5, revision)
            statement.setString(6, athleteId)
            statement.setString(7, ownerId)
            statement.executeUpdate()
        }
    }

    private fun upsertWeight(
        connection: Connection,
        ownerId: String,
        revision: Long,
        weight: WeightDto,
    ) {
        val athleteId = normalizeUuid(weight.athleteId, "weight.athleteId")
        if (weight.weightTenths !in 0..MAX_WEIGHT_TENTHS) {
            throw invalidRequest("Field 'weight.weightTenths' must be in 0..$MAX_WEIGHT_TENTHS")
        }
        ensureOwnedAthlete(connection, athleteId, ownerId)
        connection.prepareStatement(
            """
            INSERT INTO athlete_weights ($ATHLETE_ID, $DATE_MILLIS, weight_tenths, server_revision)
            VALUES (?, ?, ?, ?)
            ON CONFLICT($ATHLETE_ID, $DATE_MILLIS) DO UPDATE SET
                weight_tenths = excluded.weight_tenths,
                server_revision = excluded.server_revision
            """.trimIndent()
        ).use { statement ->
            statement.setString(1, athleteId)
            statement.setLong(2, weight.dateMillis)
            statement.setInt(3, weight.weightTenths)
            statement.setLong(4, revision)
            statement.executeUpdate()
        }
    }

    private fun upsertTraining(
        connection: Connection,
        ownerId: String,
        revision: Long,
        training: TrainingDto,
        newFile: StoredFile?,
    ) {
        val trainingId = normalizeUuid(training.id, "training.id")
        if (SyncTrainingType.entries.none { it.name == training.type }) {
            throw invalidRequest("Unsupported training type")
        }
        val existing = findTrainingState(connection, trainingId)
        if (existing != null && existing.ownerId != ownerId) {
            throw forbidden("Training belongs to another account")
        }

        val orders = HashSet<Int>()
        val pieces = training.pieces.map { piece ->
            val pieceAthleteId = normalizeUuid(piece.athleteId, "piece.athleteId")
            validatePiece(piece)
            if (!orders.add(piece.order)) {
                throw invalidRequest("Duplicate piece order")
            }
            ensureOwnedAthlete(connection, pieceAthleteId, ownerId)
            piece.copy(athleteId = pieceAthleteId)
        }

        val fileExtension = newFile?.extension ?: existing?.fileExtension
        val fileSha256 = newFile?.sha256 ?: existing?.fileSha256
        val fileSizeBytes = newFile?.sizeBytes ?: existing?.fileSizeBytes

        if (existing == null) {
            connection.prepareStatement(
                """
                INSERT INTO trainings (
                    id, $OWNER_ID, $DATE_MILLIS, type, $SOURCE_FILE_EXTENSION, $SOURCE_FILE_SHA256,
                    $SOURCE_FILE_SIZE_BYTES, server_revision
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, trainingId)
                statement.setString(2, ownerId)
                statement.setLong(3, training.dateMillis)
                statement.setString(4, training.type)
                statement.setString(5, fileExtension)
                statement.setString(6, fileSha256)
                statement.setNullableLong(7, fileSizeBytes)
                statement.setLong(8, revision)
                statement.executeUpdate()
            }
        } else {
            connection.prepareStatement(
                """
                UPDATE trainings
                SET $DATE_MILLIS = ?, type = ?, $SOURCE_FILE_EXTENSION = ?, $SOURCE_FILE_SHA256 = ?,
                    $SOURCE_FILE_SIZE_BYTES = ?, server_revision = ?
                WHERE id = ? AND $OWNER_ID = ?
                """.trimIndent()
            ).use { statement ->
                statement.setLong(1, training.dateMillis)
                statement.setString(2, training.type)
                statement.setString(3, fileExtension)
                statement.setString(4, fileSha256)
                statement.setNullableLong(5, fileSizeBytes)
                statement.setLong(6, revision)
                statement.setString(7, trainingId)
                statement.setString(8, ownerId)
                statement.executeUpdate()
            }
        }

        connection.prepareStatement("DELETE FROM training_pieces WHERE training_id = ?").use { statement ->
            statement.setString(1, trainingId)
            statement.executeUpdate()
        }
        pieces.forEach { piece -> insertPiece(connection, trainingId, piece) }
    }

    private fun prepareFile(training: TrainingDto): StoredFile? {
        val base64 = training.sourceFileBase64 ?: return null
        val extension = training.sourceFileExtension
            ?: throw invalidRequest("Field 'sourceFileExtension' is required when 'sourceFileBase64' is provided")
        return decodeAndStoreFile(
            extension = normalizeExtension(raw = extension),
            base64 = base64,
        )
    }

    private fun decodeAndStoreFile(
        extension: String,
        base64: String,
    ): StoredFile {
        val bytes = try {
            Base64.getDecoder().decode(base64)
        } catch (_: IllegalArgumentException) {
            throw ApiException(
                status = HttpStatusCode.BadRequest,
                code = ApiErrorCodes.INVALID_BASE64,
                message = "sourceFileBase64 is not valid base64",
            )
        }
        val sha256 = Hashing.sha256Hex(bytes)
        fileStorage.store(
            sha256 = sha256,
            bytes = bytes,
        )
        return StoredFile(
            extension = extension,
            sha256 = sha256,
            sizeBytes = bytes.size.toLong(),
        )
    }

    private fun normalizeExtension(raw: String): String {
        val normalized = raw.trim().removePrefix(".").lowercase()
        val isValid = normalized.length in 1..MAX_EXTENSION_LENGTH &&
                normalized.all { symbol -> symbol in 'a'..'z' || symbol in '0'..'9' }
        return if (isValid) normalized else throw invalidRequest("Invalid source file extension")
    }

    private fun insertPiece(
        connection: Connection,
        trainingId: String,
        piece: PieceDto,
    ) {
        connection.prepareStatement(
            """
            INSERT INTO training_pieces (
                training_id, order_index, $ATHLETE_ID, distance_meters, time_millis, stroke_rate,
                average_heart_rate, max_heart_rate, recovery_heart_rate, lactate,
                source_file_index, source_interval_index
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { statement ->
            statement.setString(1, trainingId)
            statement.setInt(2, piece.order)
            statement.setString(3, piece.athleteId)
            statement.setInt(4, piece.distanceMeters)
            statement.setLong(5, piece.timeMillis)
            statement.setDouble(6, piece.strokeRate)
            statement.setNullableInt(7, piece.averageHeartRate)
            statement.setNullableInt(8, piece.maxHeartRate)
            statement.setNullableInt(9, piece.recoveryHeartRate)
            statement.setNullableDouble(10, piece.lactate)
            statement.setNullableInt(11, piece.sourceFileIndex)
            statement.setNullableInt(12, piece.sourceIntervalIndex)
            statement.executeUpdate()
        }
    }

    private fun findTrainingState(
        connection: Connection,
        trainingId: String,
    ): TrainingState? = connection.prepareStatement(
        """
            SELECT $OWNER_ID, $SOURCE_FILE_EXTENSION, $SOURCE_FILE_SHA256, $SOURCE_FILE_SIZE_BYTES
            FROM trainings
            WHERE id = ?
            """.trimIndent()
    ).use { statement ->
        statement.setString(1, trainingId)
        statement.executeQuery().use { result ->
            if (result.next()) {
                TrainingState(
                    ownerId = result.getString(OWNER_ID),
                    fileExtension = result.getString(SOURCE_FILE_EXTENSION),
                    fileSha256 = result.getString(SOURCE_FILE_SHA256),
                    fileSizeBytes = result.getNullableLong(column = SOURCE_FILE_SIZE_BYTES),
                )
            } else {
                null
            }
        }
    }

    private fun resolvePullUpperBound(
        connection: Connection,
        userId: String,
        since: Long,
        currentRevision: Long,
    ): Long {
        if (currentRevision <= since) {
            return currentRevision
        }
        var accumulatedRows = 0
        var lastIncludedRevision = since
        connection.prepareStatement(
            """
            SELECT server_revision, COUNT(*) AS row_count
            FROM (
                SELECT server_revision
                FROM athletes
                WHERE server_revision > ? AND server_revision <= ?
                  AND (
                      $OWNER_ID = ? OR $OWNER_ID IN (SELECT athlete_user_id FROM access_links WHERE trainer_user_id = ?)
                  )
                UNION ALL
                SELECT aw.server_revision
                FROM athlete_weights aw
                JOIN athletes a ON a.id = aw.$ATHLETE_ID
                WHERE aw.server_revision > ? AND aw.server_revision <= ?
                  AND (
                      a.$OWNER_ID = ? OR a.$OWNER_ID IN (SELECT athlete_user_id FROM access_links WHERE trainer_user_id = ?)
                  )
                UNION ALL
                SELECT server_revision
                FROM trainings
                WHERE server_revision > ? AND server_revision <= ?
                  AND (
                      $OWNER_ID = ? OR $OWNER_ID IN (SELECT athlete_user_id FROM access_links WHERE trainer_user_id = ?)
                  )
            )
            GROUP BY server_revision
            ORDER BY server_revision
            """.trimIndent()
        ).use { statement ->
            var parameterIndex = 1
            repeat(3) {
                statement.setLong(parameterIndex++, since)
                statement.setLong(parameterIndex++, currentRevision)
                statement.setString(parameterIndex++, userId)
                statement.setString(parameterIndex++, userId)
            }
            statement.executeQuery().use { result ->
                while (result.next()) {
                    val revision = result.getLong("server_revision")
                    val rowCount = result.getInt("row_count")
                    if (accumulatedRows > 0 && accumulatedRows + rowCount > MAX_PULL_ROWS) {
                        // Все строки одной ревизии отдаются целиком, поэтому страница
                        // заканчивается на предыдущей ревизии.
                        return lastIncludedRevision
                    }
                    accumulatedRows += rowCount
                    lastIncludedRevision = revision
                    if (accumulatedRows >= MAX_PULL_ROWS) {
                        return revision
                    }
                }
            }
        }
        return currentRevision
    }

    private fun queryAthletes(
        connection: Connection,
        userId: String,
        since: Long,
        upToRevision: Long,
    ): List<AthleteDto> {
        val athletes = mutableListOf<AthleteDto>()
        connection.prepareStatement(
            """
            SELECT id, $OWNER_ID, name, date_of_birth_millis, is_male, speed_coach_serial
            FROM athletes
            WHERE server_revision > ? AND server_revision <= ?
              AND (
                  $OWNER_ID = ? OR $OWNER_ID IN (SELECT athlete_user_id FROM access_links WHERE trainer_user_id = ?)
              )
            ORDER BY id
            """.trimIndent()
        ).use { statement ->
            statement.setLong(1, since)
            statement.setLong(2, upToRevision)
            statement.setString(3, userId)
            statement.setString(4, userId)
            statement.executeQuery().use { result ->
                while (result.next()) {
                    athletes += AthleteDto(
                        id = result.getString("id"),
                        ownerAccountId = result.getString(OWNER_ID),
                        name = result.getString("name"),
                        dateOfBirthMillis = result.getLong("date_of_birth_millis"),
                        isMale = result.getInt("is_male") != 0,
                        speedCoachSerial = result.getString("speed_coach_serial"),
                    )
                }
            }
        }
        return athletes
    }

    private fun queryWeights(
        connection: Connection,
        userId: String,
        since: Long,
        upToRevision: Long,
    ): List<WeightDto> {
        val weights = mutableListOf<WeightDto>()
        connection.prepareStatement(
            """
            SELECT aw.$ATHLETE_ID, a.$OWNER_ID, aw.$DATE_MILLIS, aw.weight_tenths
            FROM athlete_weights aw
            JOIN athletes a ON a.id = aw.$ATHLETE_ID
            WHERE aw.server_revision > ? AND aw.server_revision <= ?
              AND (
                  a.$OWNER_ID = ?
                  OR a.$OWNER_ID IN (SELECT athlete_user_id FROM access_links WHERE trainer_user_id = ?)
              )
            ORDER BY aw.$ATHLETE_ID, aw.$DATE_MILLIS
            """.trimIndent()
        ).use { statement ->
            statement.setLong(1, since)
            statement.setLong(2, upToRevision)
            statement.setString(3, userId)
            statement.setString(4, userId)
            statement.executeQuery().use { result ->
                while (result.next()) {
                    weights += WeightDto(
                        athleteId = result.getString(ATHLETE_ID),
                        ownerAccountId = result.getString(OWNER_ID),
                        dateMillis = result.getLong(DATE_MILLIS),
                        weightTenths = result.getInt("weight_tenths"),
                    )
                }
            }
        }
        return weights
    }

    private fun queryTrainings(
        connection: Connection,
        userId: String,
        since: Long,
        upToRevision: Long,
    ): List<TrainingDto> {
        val trainings = mutableListOf<TrainingDto>()
        connection.prepareStatement(
            """
            SELECT id, $OWNER_ID, $DATE_MILLIS, type, $SOURCE_FILE_EXTENSION, $SOURCE_FILE_SHA256, $SOURCE_FILE_SIZE_BYTES
            FROM trainings
            WHERE server_revision > ? AND server_revision <= ?
              AND (
                  $OWNER_ID = ? OR $OWNER_ID IN (SELECT athlete_user_id FROM access_links WHERE trainer_user_id = ?)
              )
            ORDER BY id
            """.trimIndent()
        ).use { statement ->
            statement.setLong(1, since)
            statement.setLong(2, upToRevision)
            statement.setString(3, userId)
            statement.setString(4, userId)
            statement.executeQuery().use { result ->
                while (result.next()) {
                    trainings += TrainingDto(
                        id = result.getString("id"),
                        ownerAccountId = result.getString(OWNER_ID),
                        dateMillis = result.getLong(DATE_MILLIS),
                        type = result.getString("type"),
                        pieces = emptyList(),
                        sourceFileExtension = result.getString(SOURCE_FILE_EXTENSION),
                        sourceFileSha256 = result.getString(SOURCE_FILE_SHA256),
                        sourceFileSizeBytes = result.getNullableLong(column = SOURCE_FILE_SIZE_BYTES),
                    )
                }
            }
        }
        val piecesByTraining = queryPieces(
            connection = connection,
            trainingIds = trainings.map { training -> training.id },
        )
        return trainings.map { training ->
            training.copy(pieces = piecesByTraining[training.id].orEmpty())
        }
    }

    private fun queryPieces(
        connection: Connection,
        trainingIds: List<String>,
    ): Map<String, List<PieceDto>> {
        val piecesByTraining = HashMap<String, MutableList<PieceDto>>()
        trainingIds.chunked(SQLITE_IN_CHUNK).forEach { chunk ->
            val placeholders = chunk.joinToString(separator = ",") { "?" }
            connection.prepareStatement(
                """
                SELECT training_id, $ATHLETE_ID, order_index, distance_meters, time_millis, stroke_rate,
                       average_heart_rate, max_heart_rate, recovery_heart_rate, lactate,
                       source_file_index, source_interval_index
                FROM training_pieces
                WHERE training_id IN ($placeholders)
                ORDER BY training_id, order_index
                """.trimIndent()
            ).use { statement ->
                chunk.forEachIndexed { index, trainingId ->
                    statement.setString(index + 1, trainingId)
                }
                statement.executeQuery().use { result ->
                    while (result.next()) {
                        val trainingId = result.getString("training_id")
                        piecesByTraining
                            .getOrPut(trainingId) { mutableListOf() }
                            .add(
                                PieceDto(
                                    athleteId = result.getString(ATHLETE_ID),
                                    order = result.getInt("order_index"),
                                    distanceMeters = result.getInt("distance_meters"),
                                    timeMillis = result.getLong("time_millis"),
                                    strokeRate = result.getDouble("stroke_rate"),
                                    averageHeartRate = result.getNullableInt("average_heart_rate"),
                                    maxHeartRate = result.getNullableInt("max_heart_rate"),
                                    recoveryHeartRate = result.getNullableInt("recovery_heart_rate"),
                                    lactate = result.getNullableDouble("lactate"),
                                    sourceFileIndex = result.getNullableInt("source_file_index"),
                                    sourceIntervalIndex = result.getNullableInt("source_interval_index"),
                                )
                            )
                    }
                }
            }
        }
        return piecesByTraining
    }

    private fun ownerOfAthlete(
        connection: Connection,
        athleteId: String,
    ): String? =
        connection.prepareStatement("SELECT $OWNER_ID FROM athletes WHERE id = ?").use { statement ->
            statement.setString(1, athleteId)
            statement.executeQuery().use { result ->
                if (result.next()) {
                    result.getString(OWNER_ID)
                } else {
                    null
                }
            }
        }

    private fun ensureOwnedAthlete(
        connection: Connection,
        athleteId: String,
        ownerId: String,
    ) {
        val existingOwnerId = ownerOfAthlete(connection, athleteId)
            ?: throw ApiException(
                status = HttpStatusCode.BadRequest,
                code = ApiErrorCodes.UNKNOWN_ATHLETE,
                message = "Athlete does not exist",
            )
        if (existingOwnerId != ownerId) {
            throw forbidden(message = ATHLETE_BELONGS_TO_ANOTHER_ACCOUNT)
        }
    }

    private fun normalizeUuid(
        value: String,
        field: String,
    ): String {
        if (!UUID_PATTERN.matches(value)) {
            throw invalidRequest("Field '$field' must be a UUID")
        }
        return value.lowercase()
    }

    private fun validatePiece(piece: PieceDto) {
        when {
            piece.order < 0 -> throw invalidRequest("Field 'piece.order' must be 0-based and non-negative")
            piece.distanceMeters < 0 || piece.timeMillis < 0L ->
                throw invalidRequest("Piece distance and time must be non-negative")

            !piece.strokeRate.isFinite() || piece.strokeRate < 0.0 ->
                throw invalidRequest("Field 'piece.strokeRate' must be finite and non-negative")
        }
    }

    private fun invalidRequest(message: String): ApiException = ApiException(
        status = HttpStatusCode.BadRequest,
        code = ApiErrorCodes.INVALID_REQUEST,
        message = message,
    )

    private fun forbidden(message: String): ApiException = ApiException(
        status = HttpStatusCode.Forbidden,
        code = ApiErrorCodes.FORBIDDEN,
        message = message,
    )

    companion object {

        private val UUID_PATTERN = Regex(
            pattern = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
            option = RegexOption.IGNORE_CASE,
        )
        private const val MAX_EXTENSION_LENGTH = 16
        private const val MAX_NAME_LENGTH = 128
        private const val MAX_SERIAL_LENGTH = 64
        private const val MAX_WEIGHT_TENTHS = 5_000
        private const val MAX_PULL_ROWS = 200
        private const val SQLITE_IN_CHUNK = 500

        private const val ATHLETE_BELONGS_TO_ANOTHER_ACCOUNT = "Athlete belongs to another account"

        private const val SOURCE_FILE_SIZE_BYTES = "source_file_size_bytes"
        private const val SOURCE_FILE_SHA256 = "source_file_sha256"
        private const val SOURCE_FILE_EXTENSION = "source_file_extension"
        private const val ATHLETE_ID = "athlete_id"
        private const val DATE_MILLIS = "date_millis"
        private const val OWNER_ID = "owner_id"
    }
}

private fun PreparedStatement.setNullableInt(
    index: Int,
    value: Int?,
) {
    if (value == null) {
        setNull(index, Types.INTEGER)
    } else {
        setInt(index, value)
    }
}

private fun PreparedStatement.setNullableLong(
    index: Int,
    value: Long?,
) {
    if (value == null) {
        setNull(index, Types.BIGINT)
    } else {
        setLong(index, value)
    }
}

private fun PreparedStatement.setNullableDouble(
    index: Int,
    value: Double?,
) {
    if (value == null) {
        setNull(index, Types.REAL)
    } else {
        setDouble(index, value)
    }
}

private fun java.sql.ResultSet.getNullableInt(column: String): Int? {
    val value = getInt(column)
    return if (wasNull()) null else value
}

private fun java.sql.ResultSet.getNullableLong(column: String): Long? {
    val value = getLong(column)
    return if (wasNull()) null else value
}

private fun java.sql.ResultSet.getNullableDouble(column: String): Double? {
    val value = getDouble(column)
    return if (wasNull()) null else value
}