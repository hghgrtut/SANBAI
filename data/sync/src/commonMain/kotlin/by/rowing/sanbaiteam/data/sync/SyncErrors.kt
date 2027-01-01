package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.data.sync.generated.resources.Res
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_file_unavailable
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_forbidden
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_invalid_credentials
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_invalid_data
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_invalid_request
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_invite_not_found
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_local_unclaimed
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_network
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_not_found
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_own_invite_code
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_payload_too_large
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_server
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_session
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_too_many_requests
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_unauthorized
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_unknown
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_unknown_athlete
import by.rowing.sanbaiteam.data.sync.generated.resources.sync_error_username_taken
import org.jetbrains.compose.resources.StringResource

@AllowDetektPublic
enum class SyncErrorKind(val errorResId: StringResource) {
    NETWORK(errorResId = Res.string.sync_error_network),
    SESSION_MISSING(errorResId = Res.string.sync_error_session),
    UNAUTHORIZED(errorResId = Res.string.sync_error_unauthorized),
    FORBIDDEN(errorResId = Res.string.sync_error_forbidden),
    NOT_FOUND(errorResId = Res.string.sync_error_not_found),
    INVALID_CREDENTIALS(errorResId = Res.string.sync_error_invalid_credentials),
    USERNAME_TAKEN(errorResId = Res.string.sync_error_username_taken),
    INVITE_NOT_FOUND(errorResId = Res.string.sync_error_invite_not_found),
    OWN_INVITE_CODE(errorResId = Res.string.sync_error_own_invite_code),
    INVALID_REQUEST(errorResId = Res.string.sync_error_invalid_request),
    INVALID_BASE64(errorResId = Res.string.sync_error_invalid_data),
    UNKNOWN_ATHLETE(errorResId = Res.string.sync_error_unknown_athlete),
    PAYLOAD_TOO_LARGE(errorResId = Res.string.sync_error_payload_too_large),
    FILE_TOO_LARGE(errorResId = Res.string.sync_error_payload_too_large),
    TOO_MANY_REQUESTS(errorResId = Res.string.sync_error_too_many_requests),
    FILE_UNAVAILABLE(errorResId = Res.string.sync_error_file_unavailable),
    SERVER_ERROR(errorResId = Res.string.sync_error_server),
    UNKNOWN(errorResId = Res.string.sync_error_unknown),
    LOCAL_DATA_UNCLAIMED(errorResId = Res.string.sync_error_local_unclaimed),
}

@AllowDetektPublic
class SyncException(
    val kind: SyncErrorKind,
    val serverCode: String? = null,
    cause: Throwable? = null,
) : Exception(kind.name, cause)
