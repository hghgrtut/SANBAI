package by.rowing.sanbaiteam.server

import io.ktor.http.HttpStatusCode

internal class ApiException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
) : RuntimeException(message)