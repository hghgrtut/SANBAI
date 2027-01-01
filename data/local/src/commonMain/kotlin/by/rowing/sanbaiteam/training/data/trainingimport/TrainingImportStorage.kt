package by.rowing.sanbaiteam.training.data.trainingimport

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic

@AllowDetektPublic
const val FIT_FILE_EXTENSION = "fit"

@AllowDetektPublic
interface TrainingImportStorage {

    fun saveImportFile(
        trainingId: Long,
        source: TrainingImportSource,
        serial: String?,
        fileExtension: String,
        bytes: ByteArray
    ): String

    fun readImportFile(relativePath: String): ByteArray?

    fun importFileSize(relativePath: String): Long? = readImportFile(relativePath)?.size?.toLong()

    fun deleteImportFile(relativePath: String)
}

private const val MAX_EXTENSION_LENGTH = 16

/** Нормализует расширение по контракту: trim, без точки, нижний регистр, `[a-z0-9]`, длина 1..16. */
@AllowDetektPublic
fun normalizeTrainingFileExtension(raw: String?): String? {
    val normalized = raw.orEmpty()
        .trim()
        .trimStart('.')
        .lowercase()
        .takeIf { extension -> extension.isNotEmpty() && extension.length <= MAX_EXTENSION_LENGTH }
        ?.takeIf { extension -> extension.all { symbol -> symbol in 'a'..'z' || symbol in '0'..'9' } }
    return normalized
}

@AllowDetektPublic
fun safeTrainingFileExtension(raw: String?): String =
    normalizeTrainingFileExtension(raw) ?: FIT_FILE_EXTENSION