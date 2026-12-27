package by.rowing.sanbaiteam.server.files

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal class FileStorage(private val filesDir: Path) {

    init {
        Files.createDirectories(filesDir)
    }

    fun store(
        sha256: String,
        bytes: ByteArray,
    ): Path {
        val target = pathFor(sha256)
        if (Files.exists(target)) {
            return target
        }

        val tempFile = Files.createTempFile(filesDir, TEMP_PREFIX, TEMP_SUFFIX)
        try {
            Files.write(tempFile, bytes)
            try {
                try {
                    Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tempFile, target)
                }
            } catch (_: FileAlreadyExistsException) {
                // другой вызов успел записать те же байты под тем же sha256
            }
        } finally {
            Files.deleteIfExists(tempFile)
        }
        return target
    }

    fun pathFor(sha256: String): Path {
        require(SHA256_PATTERN.matches(sha256)) { "Invalid file key" }
        return filesDir.resolve(sha256)
    }

    companion object {

        private val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")
        private const val TEMP_PREFIX = "upload-"
        private const val TEMP_SUFFIX = ".tmp"
    }
}