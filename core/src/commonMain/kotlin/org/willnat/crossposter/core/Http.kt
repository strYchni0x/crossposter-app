package org.willnat.crossposter.core

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

const val APP_NAME = "Crossposter"
const val APP_VERSION = "0.1.0"

val CrossposterJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** HTTP-Client fuer alle Netzwerke. Ohne [engine] wird die Plattform-Engine genommen (JVM: OkHttp). */
fun createHttpClient(engine: HttpClientEngine? = null): HttpClient {
    val config: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        install(ContentNegotiation) { json(CrossposterJson) }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
        }
        install(UserAgent) { agent = "$APP_NAME/$APP_VERSION" }
    }
    return if (engine != null) HttpClient(engine, config) else HttpClient(config)
}
