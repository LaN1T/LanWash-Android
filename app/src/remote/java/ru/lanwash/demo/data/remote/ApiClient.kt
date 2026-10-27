package ru.lanwash.demo.data.remote

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import ru.lanwash.demo.BuildConfig

/** Ошибка сервера с текстом для пользователя (`{"error": "..."}`). */
class ApiException(val status: Int, message: String) : IllegalStateException(message)

/** Тонкий HTTP-клиент API LanWash (docs/API.md в LanWash-Backend). Токен сессии подставляет [tokenProvider]. */
@Singleton
class ApiClient @Inject constructor() {
    private val baseUrl = BuildConfig.API_URL.trimEnd('/')
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; encodeDefaults = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    @Volatile var tokenProvider: () -> String? = { null }

    /** Вызывается при 401: сессия истекла, сотрудника отключили или пароль сменили на другом устройстве. */
    @Volatile var onUnauthorized: suspend () -> Unit = {}

    suspend fun get(path: String): String = execute(request(path).get())
    suspend fun delete(path: String): String = execute(request(path).delete())
    suspend fun post(path: String, body: JsonElement? = null): String = execute(request(path).post(body.toBody()))
    suspend fun patch(path: String, body: JsonElement): String = execute(request(path).patch(body.toBody()))
    suspend fun put(path: String, body: JsonElement): String = execute(request(path).put(body.toBody()))

    /** Загружает фото и возвращает его id на сервере. */
    suspend fun upload(kind: String, file: File): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("kind", kind)
            .addFormDataPart("file", "photo", file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        val raw = execute(request("/v1/media").post(body))
        return json.parseToJsonElement(raw).jsonObject["id"]?.jsonPrimitive?.contentOrNull
            ?: throw ApiException(500, "Фото не загрузилось. Попробуйте ещё раз")
    }

    /** Скачивает файл `GET path` в [target] (через временный файл, чтобы не оставить обрезанный). */
    suspend fun download(path: String, target: File): Boolean = withContext(Dispatchers.IO) {
        val response = try { call(request(path).get().build()) } catch (_: IOException) { return@withContext false }
        response.use {
            if (!it.isSuccessful) return@withContext false
            val tmp = File(target.parentFile, "${target.name}.part")
            it.body?.byteStream()?.use { input -> tmp.outputStream().use { output -> input.copyTo(output) } } ?: return@withContext false
            tmp.renameTo(target)
        }
    }

    private fun JsonElement?.toBody(): RequestBody = (this?.toString() ?: "{}").toRequestBody(jsonType)

    private fun request(path: String): Request.Builder = Request.Builder().url(baseUrl + path).apply {
        tokenProvider()?.let { header("Authorization", "Bearer $it") }
    }

    private suspend fun execute(builder: Request.Builder): String {
        val response = try {
            call(builder.build())
        } catch (_: IOException) {
            throw ApiException(0, "Нет соединения с сервером. Проверьте интернет и попробуйте ещё раз")
        }
        val (code, text) = response.use { it.code to withContext(Dispatchers.IO) { it.body?.string().orEmpty() } }
        if (code in 200..299) return text
        val message = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        if (code == 401) onUnauthorized()
        throw ApiException(code, message ?: "Сервер не ответил. Попробуйте позже")
    }

    private suspend fun call(request: Request): Response = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { continuation.resumeWith(Result.failure(e)) }
            override fun onResponse(call: Call, response: Response) { continuation.resumeWith(Result.success(response)) }
        })
    }
}
