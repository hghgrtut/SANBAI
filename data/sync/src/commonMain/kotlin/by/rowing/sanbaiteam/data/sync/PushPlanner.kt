package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.data.local.sync.OutboxCompletion
import by.rowing.sanbaiteam.core.data.local.sync.TrainingFileCompletion
import by.rowing.sanbaiteam.sync.api.SyncJson
import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto

internal data class PushItem(
    val outboxId: Long,
    val outboxVersion: Long,
    val athlete: AthleteDto? = null,
    val weight: WeightDto? = null,
    val training: TrainingDto? = null,
    val fileCompletion: TrainingFileCompletion? = null,
)

internal data class PushBatch(
    val request: SyncPushRequest,
    val completions: List<OutboxCompletion>,
    val files: List<TrainingFileCompletion>,
    val skipped: List<PushItem> = emptyList(),
)

internal fun PushItem.oversizedKind(): SyncErrorKind =
    if (training?.sourceFileBase64 != null) {
        SyncErrorKind.FILE_TOO_LARGE
    } else {
        SyncErrorKind.PAYLOAD_TOO_LARGE
    }

internal object PushBatchPlanner {

    private const val UTF8 = 1
    const val DEFAULT_MAX_BYTES = 12 * 1024 * 1024

    fun plan(
        items: List<PushItem>,
        maxBytes: Int = DEFAULT_MAX_BYTES,
    ): PushBatch {
        require(items.isNotEmpty()) { "Cannot plan an empty batch" }
        val selected = mutableListOf<PushItem>()
        val skipped = mutableListOf<PushItem>()
        var request = SyncPushRequest()
        for (item in items) {
            val candidate = append(
                request = request,
                item = item,
            )
            val size = SyncJson.encodeToString(SyncPushRequest.serializer(), candidate)
                .encodeToByteArray()
                .size + UTF8
            if (size <= maxBytes) {
                selected += item
                request = candidate
                continue
            }
            if (selected.isNotEmpty()) break
            // Элемент не влезает даже один: пропускаем его, чтобы не блокировать остальную очередь.
            skipped += item
        }
        return PushBatch(
            request = request,
            completions = selected.map { item -> OutboxCompletion(
                id = item.outboxId,
                version = item.outboxVersion,
            ) },
            files = selected.mapNotNull { item -> item.fileCompletion },
            skipped = skipped,
        )
    }

    private fun append(
        request: SyncPushRequest,
        item: PushItem,
    ): SyncPushRequest = request.copy(
        athletes = request.athletes + listOfNotNull(item.athlete),
        weights = request.weights + listOfNotNull(item.weight),
        trainings = request.trainings + listOfNotNull(item.training),
    )
}
