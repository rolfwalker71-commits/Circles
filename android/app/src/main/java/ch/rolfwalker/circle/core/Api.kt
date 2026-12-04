package ch.rolfwalker.circle.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener

class ApiException(val status: Int, message: String) : IOException(message)

object Api {
    private val client = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()
    private val socketClient = client.newBuilder().callTimeout(0, TimeUnit.SECONDS).pingInterval(25, TimeUnit.SECONDS).build()
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Serializable private data class JoinBody(val code: String, val model: String)
    @Serializable private data class PositionsBody(val positions: List<Position>)
    @Serializable private data class InviteBody(val name: String, val role: String)
    @Serializable private data class ErrorBody(val error: String? = null)

    private suspend fun call(url: String, token: String?, body: String? = null): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply {
            if (token != null) header("Authorization", "Bearer $token")
            if (body != null) post(body.toRequestBody("application/json".toMediaType()))
        }.build()
        client.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                val message = runCatching { json.decodeFromString<ErrorBody>(text).error }.getOrNull()
                throw ApiException(response.code, message ?: "Serverfehler ${response.code}")
            }
            text
        }
    }

    suspend fun join(link: JoinLink, model: String): JoinResult =
        json.decodeFromString(call("${link.server}/api/join", null, json.encodeToString(JoinBody(link.code, model))))

    suspend fun circle(account: Account): CircleState =
        json.decodeFromString(call("${account.server}/api/circle", account.token))

    suspend fun send(account: Account, positions: List<Position>) {
        call("${account.server}/api/positions", account.token, json.encodeToString(PositionsBody(positions)))
    }

    suspend fun invite(account: Account, name: String, role: String): Invite =
        json.decodeFromString(call("${account.server}/api/invites", account.token, json.encodeToString(InviteBody(name, role))))

    fun live(account: Account, listener: WebSocketListener): WebSocket = socketClient.newWebSocket(
        Request.Builder().url("${account.server}/api/ws").header("Authorization", "Bearer ${account.token}").build(),
        listener,
    )
}
