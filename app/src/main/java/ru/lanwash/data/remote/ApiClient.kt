package ru.lanwash.data.remote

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
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import ru.lanwash.BuildConfig

/** Ошибка сервера с текстом для пользователя (`{"error": "..."}`). [fromServer] — текст прислал сервер, а не запасной. */
class ApiException(val status: Int, message: String, val fromServer: Boolean = false) : IllegalStateException(message)

/** Ответ условного GET: [body] = null, если сервер ответил 304 Not Modified. [etag] — ETag ответа, если сервер его прислал. */
class ConditionalResponse(val body: String?, val etag: String?)

/** Тонкий HTTP-клиент API LanWash (docs/API.md в LanWash-Backend). Токен сессии подставляет [tokenProvider]. */
@Singleton
class ApiClient internal constructor(baseUrl: String, testInterceptor: Interceptor? = null) {
    @Inject constructor() : this(BuildConfig.API_URL)

    private val baseUrl = baseUrl.trimEnd('/')
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; encodeDefaults = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // API не перенаправляет запросы; переход с HTTPS на HTTP запрещён явно (вдобавок к network security config).
        .followSslRedirects(false)
        // Только юнит-тесты: подменяют сервер, не открывая сокетов.
        .apply { testInterceptor?.let(::addInterceptor) }
        .build()

    @Volatile var tokenProvider: () -> String? = { null }

    /** Вызывается при 401: сессия истекла, сотрудника отключили или пароль сменили на другом устройстве. */
    @Volatile var onUnauthorized: suspend () -> Unit = {}

    suspend fun get(path: String): String = execute(request(path).get()).text

    /**
     * GET с `If-None-Match`: если данные не изменились с [etag], сервер отвечает 304 без тела.
     * Старый сервер без ETag просто отдаёт 200 — тогда etag в ответе null и в следующий раз не отправляется.
     */
    suspend fun getIfChanged(path: String, etag: String?): ConditionalResponse {
        val result = execute(request(path).get().apply { etag?.let { header("If-None-Match", it) } }, notModifiedOk = etag != null)
        return ConditionalResponse(result.text.takeUnless { result.code == 304 }, result.etag)
    }
    suspend fun delete(path: String): String = execute(request(path).delete()).text
    suspend fun post(path: String, body: JsonElement? = null): String = execute(request(path).post(body.toBody())).text
    suspend fun patch(path: String, body: JsonElement): String = execute(request(path).patch(body.toBody())).text
    suspend fun put(path: String, body: JsonElement): String = execute(request(path).put(body.toBody())).text

    /** Загружает фото (JPEG, подготовленный [writeUploadJpeg]) и возвращает его id на сервере. */
    suspend fun upload(kind: String, file: File): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("kind", kind)
            .addFormDataPart("file", "photo.jpg", file.asRequestBody("image/jpeg".toMediaType()))
            .build()
        val raw = execute(request("/v1/media").post(body)).text
        return json.parseToJsonElement(raw).jsonObject["id"]?.jsonPrimitive?.contentOrNull
            ?: throw ApiException(500, "Фото не загрузилось. Попробуйте ещё раз")
    }

    /**
     * Скачивает файл `GET path` в [target] через свой временный файл: обрыв связи не оставляет обрезанный файл,
     * а два одновременных скачивания не пишут в один и тот же файл. Ошибка сети — false, без исключения.
     */
    suspend fun download(path: String, target: File): Boolean = withContext(Dispatchers.IO) {
        val tmp = try { File.createTempFile(target.name, ".part", target.parentFile) } catch (_: IOException) { return@withContext false }
        try {
            call(request(path).get().build()).use {
                if (!it.isSuccessful) return@withContext false
                val body = it.body ?: return@withContext false
                body.byteStream().use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
            }
            tmp.renameTo(target) || target.isFile
        } catch (_: IOException) {
            false
        } finally {
            tmp.delete()
        }
    }

    private fun JsonElement?.toBody(): RequestBody = (this?.toString() ?: "{}").toRequestBody(jsonType)

    private fun request(path: String): Request.Builder = Request.Builder().url(baseUrl + path).apply {
        tokenProvider()?.let { header("Authorization", "Bearer $it") }
    }

    private class HttpResult(val code: Int, val text: String, val etag: String?)

    private suspend fun execute(builder: Request.Builder, notModifiedOk: Boolean = false): HttpResult {
        val connectionError = "Нет соединения с сервером. Проверьте интернет и попробуйте ещё раз"
        val response = try {
            call(builder.build())
        } catch (_: IOException) {
            throw ApiException(0, connectionError)
        }
        val result = try {
            response.use { HttpResult(it.code, withContext(Dispatchers.IO) { it.body?.string().orEmpty() }, it.header("ETag")) }
        } catch (_: IOException) {
            throw ApiException(0, connectionError)
        }
        val (code, text) = result.code to result.text
        if (code in 200..299 || (code == 304 && notModifiedOk)) return result
        val message = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        if (code == 401) onUnauthorized()
        throw ApiException(code, message ?: "Сервер не ответил. Попробуйте позже", fromServer = message != null)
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
