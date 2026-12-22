package app.dowidget.data.api

import app.dowidget.data.internal.DoJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException

internal class ApiException(val code: Int, url: String) : IOException("HTTP $code for $url")

internal fun createHttpClient(): HttpClient = HttpClient(OkHttp) {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 15_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 15_000
    }
    install(ContentNegotiation) { json(DoJson) }
    install(UserAgent) { agent = "DoWidget/1.0 (Android)" }
}

internal suspend fun HttpClient.getText(url: String, params: Map<String, String> = emptyMap()): String {
    val resp: HttpResponse = get(url) {
        for ((k, v) in params) parameter(k, v)
    }
    if (!resp.status.isSuccess()) throw ApiException(resp.status.value, url)
    return resp.bodyAsText()
}
