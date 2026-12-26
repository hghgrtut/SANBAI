package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import java.nio.file.Path
import java.nio.file.Paths

@AllowDetektPublic
data class ServerConfig(
    val host: String = DEFAULT_HOST,
    val port: Int = DEFAULT_PORT,
    val dataDir: Path = Paths.get(DEFAULT_DATA_DIR),
    val maxPushBytes: Long = DEFAULT_MAX_PUSH_BYTES,
    val bcryptCost: Int = DEFAULT_BCRYPT_COST,
) {

    companion object {

        private const val DEFAULT_HOST = "127.0.0.1"
        private const val DEFAULT_PORT = 8080
        private const val DEFAULT_DATA_DIR = "sanbai-data"
        private const val DEFAULT_MAX_PUSH_BYTES = 32L * 1024L * 1024L
        private const val DEFAULT_BCRYPT_COST = 12
        private const val MIN_BCRYPT_COST = 4
        private const val MAX_BCRYPT_COST = 16

        fun fromEnvironment(
            environment: Map<String, String> = System.getenv(),
        ): ServerConfig {
            val rawCost = environment[ENV_BCRYPT_COST]?.toIntOrNull()
            return ServerConfig(
                host = environment[ENV_HOST]?.takeIf { it.isNotBlank() } ?: DEFAULT_HOST,
                port = environment[ENV_PORT]?.toIntOrNull() ?: DEFAULT_PORT,
                dataDir = Paths.get(environment[ENV_DATA_DIR]?.takeIf { it.isNotBlank() } ?: DEFAULT_DATA_DIR),
                maxPushBytes = environment[ENV_MAX_PUSH_BYTES]?.toLongOrNull() ?: DEFAULT_MAX_PUSH_BYTES,
                bcryptCost = rawCost?.coerceIn(MIN_BCRYPT_COST, MAX_BCRYPT_COST) ?: DEFAULT_BCRYPT_COST,
            )
        }

        private const val ENV_HOST = "SANBAI_HOST"
        private const val ENV_PORT = "SANBAI_PORT"
        private const val ENV_DATA_DIR = "SANBAI_DATA_DIR"
        private const val ENV_MAX_PUSH_BYTES = "SANBAI_MAX_PUSH_BYTES"
        private const val ENV_BCRYPT_COST = "SANBAI_BCRYPT_COST"
    }
}