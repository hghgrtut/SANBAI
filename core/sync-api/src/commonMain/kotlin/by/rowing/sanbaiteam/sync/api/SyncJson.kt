package by.rowing.sanbaiteam.sync.api

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.json.Json

/** Единая JSON-конфигурация клиента и сервера. */
@AllowDetektPublic
val SyncJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}