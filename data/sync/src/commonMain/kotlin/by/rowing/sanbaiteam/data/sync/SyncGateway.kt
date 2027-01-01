package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.sync.api.auth.dto.AuthResponse
import by.rowing.sanbaiteam.sync.api.auth.dto.LoginRequest
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import by.rowing.sanbaiteam.sync.api.auth.dto.RegisterRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPullResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushRequest
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPushResponse

/** Тонкий backend-agnostic интерфейс синхронизации. */
@AllowDetektPublic
interface SyncGateway {

    suspend fun register(request: RegisterRequest): AuthResponse

    suspend fun login(request: LoginRequest): AuthResponse

    suspend fun logout(token: String)

    suspend fun me(token: String): MeDto

    suspend fun link(
        token: String,
        request: LinkRequest,
    ): LinkResponse

    suspend fun push(
        token: String,
        request: SyncPushRequest,
    ): SyncPushResponse

    suspend fun pull(
        token: String,
        since: Long,
    ): SyncPullResponse

    suspend fun downloadFile(
        token: String,
        trainingId: String,
    ): ByteArray
}
