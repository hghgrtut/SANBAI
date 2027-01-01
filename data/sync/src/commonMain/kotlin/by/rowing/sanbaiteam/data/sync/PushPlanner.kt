package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.data.local.sync.TrainingFileCompletion
import by.rowing.sanbaiteam.sync.api.SyncJson
import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.sync.dto.PieceDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto

internal data class PendingPushFile(
    val relativePath: String,
    val extension: String,
    val fallbackExtension: String?,
    val fallbackSha256: String?,
    val fallbackSizeBytes: Long?,
    val sizeBytes: Long,
)

internal data class PushItem(
    val outboxId: Long,
    val outboxVersion: Long,
    val athlete: AthleteDto? = null,
    val weight: WeightDto? = null,
    val training: TrainingDto? = null,
    val fileCompletion: TrainingFileCompletion? = null,
    val pendingFile: PendingPushFile? = null,
)

internal data class PushBatch(
    val selected: List<PushItem>,
    val skipped: List<PushItem> = emptyList(),
)

internal fun PushItem.oversizedKind(): SyncErrorKind =
    if (pendingFile != null || training?.sourceFileBase64 != null) {
        SyncErrorKind.FILE_TOO_LARGE
    } else {
        SyncErrorKind.PAYLOAD_TOO_LARGE
    }

internal object PushBatchPlanner {

    const val DEFAULT_MAX_BYTES = 12 * 1024 * 1024

    private const val SEPARATOR_BYTES = 1L
    private const val PENDING_FILE_JSON_OVERHEAD = 192L

    /**
     * Подбирает элементы в батч по оценке размера JSON. Файлы на этом этапе не читаются:
     * размер Base64 оценивается по размеру файла, сама загрузка и кодирование происходят
     * только для выбранных элементов.
     */
    fun plan(
        items: List<PushItem>,
        maxBytes: Int = DEFAULT_MAX_BYTES,
    ): PushBatch {
        require(items.isNotEmpty()) { "Cannot plan an empty batch" }
        val budget = maxBytes.toLong().coerceAtLeast(0L)
        val selected = mutableListOf<PushItem>()
        val skipped = mutableListOf<PushItem>()
        var requestBytes = emptyRequestBytes()
        for (item in items) {
            val nextSize = requestBytes + estimateItemBytes(item = item) + SEPARATOR_BYTES
            if (nextSize <= budget) {
                selected += item
                requestBytes = nextSize
            } else if (selected.isNotEmpty()) {
                break
            } else {
                // Элемент не влезает даже один: пропускаем его, чтобы не блокировать остальную очередь.
                skipped += item
            }
        }
        return PushBatch(
            selected = selected,
            skipped = skipped,
        )
    }

    fun buildRequest(items: List<PushItem>): SyncPushRequest {
        val athletes = mutableListOf<AthleteDto>()
        val weights = mutableListOf<WeightDto>()
        val trainings = mutableListOf<TrainingDto>()
        items.forEach { item ->
            item.athlete?.let { athletes += it }
            item.weight?.let { weights += it }
            item.training?.let { trainings += it }
        }
        return SyncPushRequest(
            athletes = athletes,
            weights = weights,
            trainings = trainings,
        )
    }

    private fun emptyRequestBytes(): Long = SyncJson.encodeToString(
        serializer = SyncPushRequest.serializer(),
        value = SyncPushRequest()
    ).encodeToByteArray().size.toLong()

    private fun estimateItemBytes(item: PushItem): Long {
        var total = 0L
        item.athlete?.let { athlete -> total += estimateAthleteBytes(athlete) }
        item.weight?.let { weight -> total += estimateWeightBytes(weight) }
        item.training?.let { training ->
            total += estimateTrainingBytes(training)
            item.pendingFile?.let { file ->
                val base64Bytes = ((file.sizeBytes + 2) / 3) * 4
                total += base64Bytes + PENDING_FILE_JSON_OVERHEAD
            }
        }
        return total
    }

    /** Оценка сверху для JSON-размера DTO без сериализации. */
    private fun estimateAthleteBytes(athlete: AthleteDto): Long = 2L +
            fieldBytes(
                name = "id",
                valueBytes = stringBytes(athlete.id)
            ) + optionalFieldBytes(
        name = "ownerAccountId",
        value = athlete.ownerAccountId
    ) + fieldBytes(
        name = "name",
        valueBytes = stringBytes(athlete.name)
    ) + fieldBytes(
        name = "dateOfBirthMillis",
        valueBytes = LONG_BYTES
    ) + fieldBytes(
        name = "isMale",
        valueBytes = BOOLEAN_BYTES
    ) + optionalFieldBytes(
        name = "speedCoachSerial",
        value = athlete.speedCoachSerial
    )

    private fun estimateWeightBytes(weight: WeightDto): Long = 2L + fieldBytes(
        name = "athleteId",
        valueBytes = stringBytes(value = weight.athleteId)
    ) + optionalFieldBytes(
        name = "ownerAccountId",
        value = weight.ownerAccountId
    ) + fieldBytes(
        name = "dateMillis",
        valueBytes = LONG_BYTES
    ) + fieldBytes(
        name = "weightTenths",
        valueBytes = INT_BYTES
    )

    private fun estimateTrainingBytes(training: TrainingDto): Long {
        val piecesBytes = 2L + training.pieces.sumOf { piece -> estimatePieceBytes(piece) } +
                minOf(0, training.pieces.size - 1).toLong()
        return 2L + fieldBytes(
            name = "id",
            valueBytes = stringBytes(training.id)
        ) + optionalFieldBytes(
            name = "ownerAccountId",
            value = training.ownerAccountId
        ) + fieldBytes(
            name = "dateMillis",
            valueBytes = LONG_BYTES
        ) + fieldBytes(
            name = "type",
            valueBytes = stringBytes(value = training.type)
        ) + fieldBytes(
            name = "pieces",
            valueBytes = piecesBytes
        ) + optionalFieldBytes(
            name = "sourceFileExtension",
            value = training.sourceFileExtension
        ) + optionalFieldBytes(
            name = "sourceFileBase64",
            value = training.sourceFileBase64
        ) + optionalFieldBytes(
            name = "sourceFileSha256",
            value = training.sourceFileSha256
        ) + optionalFieldBytes(
            name = "sourceFileSizeBytes",
            training.sourceFileSizeBytes?.let { LONG_BYTES }
        )
    }


    private fun estimatePieceBytes(piece: PieceDto): Long = 2L + fieldBytes(
        name = "athleteId",
        valueBytes = stringBytes(piece.athleteId)
    ) + fieldBytes(
        name = "order",
        valueBytes = INT_BYTES
    ) + fieldBytes(
        name = "distanceMeters",
        valueBytes = INT_BYTES
    ) + fieldBytes(
        name = "timeMillis",
        valueBytes = LONG_BYTES
    ) + fieldBytes(
        name = "strokeRate",
        valueBytes = DOUBLE_BYTES
    ) + optionalFieldBytes(
        name = "averageHeartRate",
        valueBytes = piece.averageHeartRate?.let { INT_BYTES }
    ) + optionalFieldBytes(
        name = "maxHeartRate",
        valueBytes = piece.maxHeartRate?.let { INT_BYTES }
    ) + optionalFieldBytes(
        name = "recoveryHeartRate",
        valueBytes = piece.recoveryHeartRate?.let { INT_BYTES }
    ) + optionalFieldBytes(
        name = "lactate",
        valueBytes = piece.lactate?.let { DOUBLE_BYTES }
    ) + optionalFieldBytes(
        name = "sourceFileIndex",
        valueBytes = piece.sourceFileIndex?.let { INT_BYTES }
    ) + optionalFieldBytes(
        name = "sourceIntervalIndex",
        valueBytes = piece.sourceIntervalIndex?.let { INT_BYTES }
    )

    private fun optionalFieldBytes(
        name: String,
        value: String?,
    ): Long = if (value == null) 0L else fieldBytes(
        name = name,
        valueBytes = stringBytes(value = value)
    )

    private fun optionalFieldBytes(
        name: String,
        valueBytes: Long?,
    ): Long = if (valueBytes == null) 0L else fieldBytes(
        name = name,
        valueBytes = valueBytes
    )

    private fun fieldBytes(
        name: String,
        valueBytes: Long,
    ): Long = 4L + name.length + valueBytes

    private fun stringBytes(value: String): Long {
        val utf8Bytes = value.encodeToByteArray().size.toLong()
        val extraEscapes = value.count { symbol -> symbol == '"' || symbol == '\\' || symbol < ' ' }
        return utf8Bytes + extraEscapes * 5L + 2L
    }

    private const val LONG_BYTES = 20L
    private const val INT_BYTES = 11L
    private const val DOUBLE_BYTES = 32L
    private const val BOOLEAN_BYTES = 5L
}