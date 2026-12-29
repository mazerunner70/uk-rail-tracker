package com.ukrailtracker.localtimetable.data.remote

import com.ukrailtracker.localtimetable.BuildConfig
import com.ukrailtracker.localtimetable.data.remote.dto.BoardAnswerDto
import com.ukrailtracker.localtimetable.data.remote.dto.FailureBodyDto
import com.ukrailtracker.localtimetable.data.remote.dto.LoadProgressDto
import com.ukrailtracker.localtimetable.data.remote.dto.NetworkAnswerDto
import com.ukrailtracker.localtimetable.data.remote.dto.NetworkDiagramDto
import com.ukrailtracker.localtimetable.data.remote.dto.PairRequestDto
import com.ukrailtracker.localtimetable.data.remote.dto.ServiceDetailDto
import com.ukrailtracker.localtimetable.data.remote.dto.StationPairAnswerDto
import com.ukrailtracker.localtimetable.data.remote.mapper.toCallingPointsView
import com.ukrailtracker.localtimetable.data.remote.mapper.toDomain
import com.ukrailtracker.localtimetable.domain.AskResult
import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.model.BoardFailure
import com.ukrailtracker.localtimetable.domain.model.BoardRequest
import com.ukrailtracker.localtimetable.domain.model.BoardResult
import com.ukrailtracker.localtimetable.domain.model.CallingPointsResult
import com.ukrailtracker.localtimetable.domain.model.LoadProgress
import com.ukrailtracker.localtimetable.domain.model.NetworkAnswer
import com.ukrailtracker.localtimetable.domain.model.NetworkDiagram
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.model.StationPairAnswer
import com.ukrailtracker.localtimetable.domain.network.NetworkCursor
import com.ukrailtracker.localtimetable.domain.time.AppClock
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * HTTP client for local-timetable MCA/Kafka API (FE `createApiClient` parity).
 * No Darwin LDB keys — optional Cognito bearer via [getAccessToken].
 */
class LocalTimetableApiClient(
    baseUrl: String,
    private val client: OkHttpClient = defaultClient(),
    private val json: Json = defaultJson(),
    private val getAccessToken: (suspend () -> String?)? = null,
) {
    private val base = baseUrl.trimEnd('/')

    suspend fun startLoad(): AskResult<LoadProgress> =
        ask(path = "/load", method = "POST", trainAsk = false) { it.decode<LoadProgressDto>().toDomain() }

    suspend fun getLoadProgress(): AskResult<LoadProgress> =
        ask(path = "/load", method = "GET", trainAsk = false) { it.decode<LoadProgressDto>().toDomain() }

    suspend fun getNetwork(cursor: NetworkCursor = NetworkCursor()): AskResult<NetworkAnswer> {
        val url = "$base/network".toHttpUrl().newBuilder().apply {
            cursor.since?.let { addQueryParameter("since", it.toString()) }
            cursor.generation?.let { addQueryParameter("generation", it) }
        }.build()
        return ask(url = url.toString(), method = "GET", trainAsk = true) {
            it.decode<NetworkAnswerDto>().toDomain()
        }
    }

    suspend fun getNetworkMap(): AskResult<NetworkDiagram> =
        ask(path = "/network-map", method = "GET", trainAsk = true) {
            it.decode<NetworkDiagramDto>().toDomain()
        }

    suspend fun getBoard(crs: String, toCrs: String? = null): AskResult<BoardAnswer> {
        val url = "$base/board".toHttpUrl().newBuilder()
            .addQueryParameter("crs", crs)
            .apply {
                if (!toCrs.isNullOrBlank()) addQueryParameter("toCrs", toCrs)
            }
            .build()
        return ask(url = url.toString(), method = "GET", trainAsk = true) {
            it.decode<BoardAnswerDto>().toDomain()
        }
    }

    suspend fun getBoard(request: BoardRequest): BoardResult {
        val url = "$base/board".toHttpUrl().newBuilder()
            .addQueryParameter("crs", request.crs)
            .addQueryParameter("mode", request.mode.wire)
            .apply {
                request.toCrs?.takeIf { it.isNotBlank() }?.let { addQueryParameter("toCrs", it) }
                request.after?.takeIf { it.isNotBlank() }?.let { addQueryParameter("after", it) }
                request.before?.takeIf { it.isNotBlank() }?.let { addQueryParameter("before", it) }
                request.limit?.let { addQueryParameter("limit", it.toString()) }
            }
            .build()
        return typedBoardAsk(url.toString()) { text ->
            BoardResult.Success(text.decode<BoardAnswerDto>().toDomain())
        }
    }

    suspend fun getService(serviceGuid: String, runDate: String? = null): AskResult<ServiceDetail> {
        val url = "$base/service".toHttpUrl().newBuilder()
            .addQueryParameter("guid", serviceGuid)
            .apply {
                if (!runDate.isNullOrBlank()) addQueryParameter("runDate", runDate)
            }
            .build()
        return ask(url = url.toString(), method = "GET", trainAsk = true) {
            it.decode<ServiceDetailDto>().toDomain()
        }
    }

    suspend fun getCallingPoints(serviceGuid: String, runDate: String): CallingPointsResult {
        val url = "$base/service".toHttpUrl().newBuilder()
            .addQueryParameter("guid", serviceGuid)
            .apply {
                if (runDate.isNotBlank()) addQueryParameter("runDate", runDate)
            }
            .build()
        return typedCallingPointsAsk(url.toString(), runDate)
    }

    suspend fun postPair(earlierCrs: String, laterCrs: String): AskResult<StationPairAnswer> {
        val bodyJson = json.encodeToString(
            PairRequestDto.serializer(),
            PairRequestDto(earlierCrs = earlierCrs, laterCrs = laterCrs),
        )
        return ask(
            path = "/pair",
            method = "POST",
            trainAsk = true,
            body = bodyJson,
            contentType = JSON_MEDIA,
        ) { it.decode<StationPairAnswerDto>().toDomain() }
    }

    private suspend inline fun <T> ask(
        path: String? = null,
        url: String? = null,
        method: String,
        trainAsk: Boolean,
        body: String? = null,
        contentType: okhttp3.MediaType? = null,
        crossinline map: (String) -> T,
    ): AskResult<T> = withContext(Dispatchers.IO) {
        try {
            val request = buildRequest(url ?: "$base$path", method, body, contentType, getAccessToken?.invoke())
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty().ifBlank { "{}" }
                val failure = failureOf(response.code, response.isSuccessful, trainAsk, text)
                if (failure != null) {
                    failure
                } else {
                    runCatching { map(text) }.fold(
                        onSuccess = { AskResult.Ok(it) },
                        onFailure = { AskResult.Err(kind = AskResult.Kind.Parse) },
                    )
                }
            }
        } catch (_: Exception) {
            AskResult.Err(kind = AskResult.Kind.Comms)
        }
    }

    private fun buildRequest(
        target: String,
        method: String,
        body: String?,
        contentType: okhttp3.MediaType?,
        token: String?,
    ): Request {
        // OkHttp requires a non-null body for POST/PUT/PATCH (empty OK for startLoad).
        val requestBody = when {
            body != null -> body.toRequestBody(contentType ?: JSON_MEDIA)
            method == "POST" || method == "PUT" || method == "PATCH" ->
                ByteArray(0).toRequestBody(null)
            else -> null
        }
        val builder = Request.Builder()
            .url(target)
            .method(method, requestBody)
            .header("Accept", "application/json")
        // Do NOT set Accept-Encoding: gzip manually — OkHttp then skips transparent
        // gunzip and response.body.string() is raw compressed bytes (network-map fail).
        if (body != null && contentType != null) {
            builder.header("Content-Type", contentType.toString())
        }
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder.build()
    }

    /** The error to return for this response, or null when the body should be mapped. */
    private fun failureOf(
        code: Int,
        successful: Boolean,
        trainAsk: Boolean,
        text: String,
    ): AskResult.Err? {
        if (trainAsk && code == 503) {
            val reason = runCatching {
                json.decodeFromString(FailureBodyDto.serializer(), text)
            }.getOrNull()?.reason
            if (reason != null && reason in FAILURE_REASONS) {
                return AskResult.Err(kind = AskResult.Kind.TrainFailure, reason = reason)
            }
        }
        if (successful) return null
        return AskResult.Err(
            kind = if (trainAsk) AskResult.Kind.TrainFailure else AskResult.Kind.Parse,
            reason = if (code == 401 || code == 403) "sign-in required" else null,
        )
    }

    private suspend fun typedBoardAsk(
        url: String,
        map: (String) -> BoardResult.Success,
    ): BoardResult = withContext(Dispatchers.IO) {
        try {
            val request = buildRequest(url, "GET", null, null, getAccessToken?.invoke())
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                boardFailureOf(response.code, response.isSuccessful, text)?.let {
                    return@withContext BoardResult.Failure(it)
                }
                runCatching { map(text.ifBlank { "{}" }) }.fold(
                    onSuccess = { it },
                    onFailure = { BoardResult.Failure(BoardFailure.Decode) },
                )
            }
        } catch (timeout: SocketTimeoutException) {
            BoardResult.Failure(BoardFailure.Timeout)
        } catch (timeout: InterruptedIOException) {
            BoardResult.Failure(BoardFailure.Timeout)
        } catch (_: Exception) {
            BoardResult.Failure(BoardFailure.Network)
        }
    }

    private suspend fun typedCallingPointsAsk(url: String, runDate: String): CallingPointsResult =
        withContext(Dispatchers.IO) {
            try {
                val request = buildRequest(url, "GET", null, null, getAccessToken?.invoke())
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.code == 404) return@withContext CallingPointsResult.NotFound
                    boardFailureOf(response.code, response.isSuccessful, text)?.let {
                        return@withContext CallingPointsResult.Failure(it)
                    }
                    runCatching {
                        text.ifBlank { "{}" }.decode<ServiceDetailDto>().toDomain()
                            .toCallingPointsView(runDate)
                    }.fold(
                        onSuccess = { CallingPointsResult.Success(it) },
                        onFailure = { CallingPointsResult.Failure(BoardFailure.Decode) },
                    )
                }
            } catch (timeout: SocketTimeoutException) {
                CallingPointsResult.Failure(BoardFailure.Timeout)
            } catch (timeout: InterruptedIOException) {
                CallingPointsResult.Failure(BoardFailure.Timeout)
            } catch (_: Exception) {
                CallingPointsResult.Failure(BoardFailure.Network)
            }
        }

    private fun boardFailureOf(code: Int, successful: Boolean, text: String): BoardFailure? {
        if (code == 503) {
            val reason = runCatching {
                json.decodeFromString(FailureBodyDto.serializer(), text)
            }.getOrNull()?.reason
            return when (reason) {
                "missing" -> BoardFailure.Missing
                "deleted" -> BoardFailure.Deleted
                "locked" -> BoardFailure.Locked
                "older-schema" -> BoardFailure.OlderSchema
                else -> BoardFailure.ServerError
            }
        }
        if (successful) return null
        return when (code) {
            400 -> BoardFailure.BadRequest
            401, 403 -> BoardFailure.SignInRequired
            else -> BoardFailure.ServerError
        }
    }

    private inline fun <reified T> String.decode(): T =
        json.decodeFromString(kotlinx.serialization.serializer(), this)

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        val BOARD_FAILURE_REASONS = listOf("missing", "deleted", "locked", "older-schema")
        private val FAILURE_REASONS = BOARD_FAILURE_REASONS.toSet()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor { chain ->
                        val response = chain.proceed(chain.request())
                        AppClock.syncFromHeader(response.header("X-Simulated-Clock"))
                        response
                    }
                }
            }
            .build()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
    }
}

private val BoardMode.wire: String
    get() = when (this) {
        BoardMode.Departures -> "departures"
        BoardMode.Arrivals -> "arrivals"
    }
