package by.rowing.sanbaiteam.server

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer

@AllowDetektPublic
fun main() {
    val config = ServerConfig.fromEnvironment()
    embeddedServer(
        factory = CIO,
        host = config.host,
        port = config.port,
    ) { configureServer(config = config) }.start(wait = true)
}