package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.sync.api.ApiErrorCodes
import io.ktor.http.HttpStatusCode
import java.util.concurrent.ConcurrentHashMap

private data class RateWindow(
    val startsAtMillis: Long,
    val count: Int,
)

/**
 * Ограничение частоты запросов на один инстанс процесса.
 *
 * Ключи формируются по адресу клиента и имени/идентификатору аккаунта: за Funnel
 * адрес может быть общим для всех клиентов, поэтому одного IP-ключа недостаточно.
 */
internal class RateLimiter(
    private val config: RateLimitConfig,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val buckets = ConcurrentHashMap<String, RateWindow>()

    fun checkLogin(
        remoteAddress: String,
        username: String
    ) = acquireWithIp(
        key = "login",
        remoteAddress = remoteAddress,
        username = username
    )

    fun checkRegister(
        remoteAddress: String,
        username: String
    ) = acquireWithIp(
        key = "register",
        remoteAddress = remoteAddress,
        username = username
    )

    fun checkLink(userId: String) {
        acquire(
            key = "link:$userId",
            limit = config.maxRequests
        )
    }

    private fun acquireWithIp(
        key: String,
        remoteAddress: String,
        username: String
    ) {
        acquire(
            key = "$key:$remoteAddress:${username.trim().lowercase()}",
            limit = config.maxRequests
        )
        acquire(
            key = "ip:$remoteAddress",
            limit = config.maxRequests * IP_MULTIPLIER
        )
    }

    private fun acquire(
        key: String,
        limit: Int
    ) {
        val now = clock()
        var allowed = false
        buckets.compute(key) { _, window ->
            when {
                window == null || now - window.startsAtMillis >= config.windowMillis -> {
                    allowed = true
                    RateWindow(
                        startsAtMillis = now,
                        count = 1
                    )
                }
                window.count < limit -> {
                    allowed = true
                    window.copy(count = window.count + 1)
                }
                else -> window
            }
        }
        if (buckets.size > MAX_TRACKED_KEYS) {
            buckets.entries.removeIf { (_, window) -> now - window.startsAtMillis >= config.windowMillis }
        }
        if (!allowed) {
            throw ApiException(
                status = HttpStatusCode.TooManyRequests,
                code = ApiErrorCodes.TOO_MANY_REQUESTS,
                message = "Too many requests",
            )
        }
    }

    companion object {

        // Funnel может приходить с одного локального адреса для всех клиентов.
        private const val IP_MULTIPLIER = 10
        private const val MAX_TRACKED_KEYS = 10_000
    }
}