package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.data.local.sync.TrainingFileCompletion
import by.rowing.sanbaiteam.sync.api.SyncJson
import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class PushBatchPlannerTest {

    @Test
    fun planKeepsOrderAndReturnsCompletionsForSelectedItems() {
        val items = listOf(
            athleteItem(
                id = 1,
                outboxId = 10
            ),
            weightItem(
                id = 2,
                outboxId = 11
            ),
            trainingItem(
                id = 3,
                outboxId = 12,
                base64 = encodeBase64(ByteArray(16)),
            ),
        )
        val batch = PushBatchPlanner.plan(
            items = items,
            maxBytes = PushBatchPlanner.DEFAULT_MAX_BYTES,
        )
        val request = PushBatchPlanner.buildRequest(items = batch.selected)
        assertEquals(
            expected = 1,
            actual = request.athletes.size
        )
        assertEquals(
            expected = 1,
            actual = request.weights.size
        )
        assertEquals(
            expected = 1,
            actual = request.trainings.size
        )
        assertEquals(
            expected = listOf(10L to 1L, 11L to 2L, 12L to 3L),
            actual = batch.selected.map { item -> item.outboxId to item.outboxVersion },
        )
        val files = batch.selected.mapNotNull { item -> item.fileCompletion }
        assertEquals(
            expected = 1,
            actual = files.size
        )
        assertEquals(
            expected = "sync-3",
            actual = files.single().syncId
        )
    }

    @Test
    fun planSplitsIntoBatchesWithinBudgetAndLosesNothing() {
        val items = (1..20).map { index ->
            trainingItem(
                id = index.toLong(),
                outboxId = index.toLong(),
                base64 = encodeBase64(ByteArray(256)),
            )
        }
        val budget = measure(items.take(2))
        var remaining = items
        val planned = mutableListOf<PushItem>()
        var batches = 0
        while (remaining.isNotEmpty()) {
            val batch = PushBatchPlanner.plan(
                items = remaining,
                maxBytes = budget,
            )
            val selected = batch.selected.mapNotNull { item -> item.training?.id }
            assertTrue(selected.isNotEmpty())
            assertTrue(measure(remaining.take(selected.size)) <= budget)
            planned += remaining.take(selected.size)
            remaining = remaining.drop(selected.size)
            batches++
        }
        assertEquals(
            expected = items,
            actual = planned
        )
        assertTrue(batches > 1)
    }

    @Test
    fun oversizedTrainingFileIsSkippedWithFileTooLarge() {
        val item = trainingItem(
            id = 1,
            outboxId = 1,
            base64 = encodeBase64(ByteArray(1024)),
        )
        val batch = PushBatchPlanner.plan(
            items = listOf(item),
            maxBytes = 256,
        )
        assertTrue(batch.selected.isEmpty())
        assertTrue(PushBatchPlanner.buildRequest(batch.selected).trainings.isEmpty())
        assertEquals(
            expected = 1,
            actual = batch.skipped.size
        )
        assertEquals(
            expected = SyncErrorKind.FILE_TOO_LARGE,
            actual = batch.skipped.single().oversizedKind()
        )
    }

    @Test
    fun oversizedMetadataWithoutFileIsSkippedWithPayloadTooLarge() {
        val item = athleteItem(
            id = 1,
            outboxId = 1
        )
        val batch = PushBatchPlanner.plan(
            items = listOf(item),
            maxBytes = 16,
        )
        assertTrue(batch.selected.isEmpty())
        assertTrue(batch.skipped.isNotEmpty())
        assertEquals(
            expected = SyncErrorKind.PAYLOAD_TOO_LARGE,
            actual = batch.skipped.single().oversizedKind()
        )
    }

    @Test
    fun oversizedItemDoesNotBlockSubsequentItems() {
        val oversized = trainingItem(
            id = 1,
            outboxId = 1,
            base64 = encodeBase64(ByteArray(1024)),
        )
        val normal = athleteItem(
            id = 2,
            outboxId = 2
        )
        val batch = PushBatchPlanner.plan(
            items = listOf(oversized, normal),
            maxBytes = 512,
        )
        assertEquals(
            expected = listOf(2L),
            actual = batch.selected.map { item -> item.outboxId }
        )
        assertEquals(
            expected = 1,
            actual = batch.skipped.size
        )
        assertEquals(
            expected = 1L,
            actual = batch.skipped.single().outboxId
        )
    }

    @Test
    fun defaultBudgetStaysBelowServerPayloadLimit() {
        assertTrue(PushBatchPlanner.DEFAULT_MAX_BYTES < 32 * 1024 * 1024)
    }

    private fun measure(items: List<PushItem>): Int {
        var request = SyncPushRequest()
        for (item in items) {
            request = request.copy(
                athletes = request.athletes + listOfNotNull(item.athlete),
                weights = request.weights + listOfNotNull(item.weight),
                trainings = request.trainings + listOfNotNull(item.training),
            )
        }
        return SyncJson.encodeToString(SyncPushRequest.serializer(), request)
            .encodeToByteArray()
            .size + 1
    }

    private fun athleteItem(
        id: Long,
        outboxId: Long,
    ): PushItem = PushItem(
        outboxId = outboxId,
        outboxVersion = id,
        athlete = AthleteDto(
            id = "sync-$id",
            name = "Спортсмен $id",
            dateOfBirthMillis = 0L,
            isMale = true,
        ),
    )

    private fun weightItem(
        id: Long,
        outboxId: Long,
    ): PushItem = PushItem(
        outboxId = outboxId,
        outboxVersion = id,
        weight = WeightDto(
            athleteId = "sync-$id",
            dateMillis = 1_700_000_000_000L,
            weightTenths = 725,
        ),
    )

    private fun trainingItem(
        id: Long,
        outboxId: Long,
        base64: String?,
    ): PushItem = PushItem(
        outboxId = outboxId,
        outboxVersion = id,
        training = TrainingDto(
            id = "sync-$id",
            dateMillis = 1_700_000_000_000L,
            type = "INTERVALS",
            sourceFileExtension = "fit",
            sourceFileBase64 = base64,
            sourceFileSha256 = if (base64 != null) "sha" else null,
            sourceFileSizeBytes = if (base64 != null) 256L else null,
        ),
        fileCompletion = if (base64 != null) {
            TrainingFileCompletion(
                syncId = "sync-$id",
                sha256 = "sha",
                sizeBytes = 256L,
                extension = "fit",
            )
        } else {
            null
        },
    )
}