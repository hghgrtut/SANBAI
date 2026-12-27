package by.rowing.sanbaiteam.sync.api

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic

@AllowDetektPublic
object ApiErrorCodes {

    const val INVALID_REQUEST = "invalid_request"
    const val INVALID_CREDENTIALS = "invalid_credentials"
    const val UNAUTHORIZED = "unauthorized"
    const val FORBIDDEN = "forbidden"
    const val NOT_FOUND = "not_found"
    const val USERNAME_TAKEN = "username_taken"
    const val INVITE_NOT_FOUND = "invite_not_found"
    const val OWN_INVITE_CODE = "own_invite_code"
    const val INVALID_BASE64 = "invalid_base64"
    const val UNKNOWN_ATHLETE = "unknown_athlete"
    const val PAYLOAD_TOO_LARGE = "payload_too_large"
    const val TOO_MANY_REQUESTS = "too_many_requests"
    const val INTERNAL = "internal_error"
}