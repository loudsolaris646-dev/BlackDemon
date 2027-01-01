package online.layersync.blackdemon.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import online.layersync.blackdemon.BuildConfig
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Config {
    const val API = "https://api.layersync.online"
    const val MANIFEST = "https://app.blackdemon.online/latest.json"
    const val BOT = "https://t.me/BlackDemonkvn_bot"
    const val SUPPORT = "https://t.me/blackdemon_support"
    const val SITE = "https://blackdemon.online"
}

class ApiError(val code: Int, message: String) : IOException(message)

data class Subscription(val servers: List<Server>, val userInfo: String)

/** Связь с панелью. Кабинет, новости и поддержка работают по ключу подписки (X-Sub-Id). */
class Api(private val token: () -> String, private val deviceId: String) {

    suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        retry { http("GET", Config.API + path, null) }
    }

    /** POST не повторяется автоматически: платёж или сообщение не должны уйти дважды. */
    suspend fun post(path: String, body: JSONObject = JSONObject(), requestId: String = ""): JSONObject = withContext(Dispatchers.IO) {
        JSONObject(http("POST", Config.API + path, body.toString(), requestId).ifBlank { "{}" })
    }

    suspend fun manifest(): String = withContext(Dispatchers.IO) {
        runCatching { retry { http("GET", Config.MANIFEST, null) } }.getOrElse { http("GET", Config.API + "/api/v1/latest", null) }
    }

    suspend fun subscription(url: String): Subscription = withContext(Dispatchers.IO) {
        retry {
            val c = open("GET", url)
            try {
                c.setRequestProperty("x-hwid", deviceId)
                c.setRequestProperty("x-device-os", "Android")
                c.setRequestProperty("x-device-model", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                val code = c.responseCode
                if (code != 200) {
                    val err = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    throw ApiError(code, when {
                        err.contains("device limit") -> "Достигнут лимит устройств. Удалите лишнее в профиле"
                        code == 403 -> "Подписка закончилась. Продлите её в профиле"
                        code == 404 -> "Ключ не найден. Проверьте ссылку"
                        else -> "Сервер подписки ответил с ошибкой $code"
                    })
                }
                val servers = Servers.parse(c.inputStream.bufferedReader().use { it.readText() })
                if (servers.isEmpty()) throw ApiError(200, "В подписке нет серверов")
                Subscription(servers, c.getHeaderField("subscription-userinfo") ?: "")
            } finally { c.disconnect() }
        }
    }

    private suspend fun <T> retry(block: () -> T): T {
        var wait = 500L
        repeat(2) {
            try { return block() } catch (e: IOException) {
                if (e is ApiError && e.code in 200..499) throw e
                delay(wait); wait *= 3
            }
        }
        return block()
    }

    private fun open(method: String, url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 8_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", "BlackDemon/${BuildConfig.VERSION_NAME} Android")
        setRequestProperty("Accept", "*/*")
    }

    private fun http(method: String, url: String, body: String?, requestId: String = ""): String {
        val c = open(method, url)
        try {
            if (url.startsWith(Config.API)) token().takeIf { it.isNotBlank() }?.let { c.setRequestProperty("X-Sub-Id", it) }
            if (requestId.isNotBlank()) c.setRequestProperty("X-Request-Id", requestId)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) throw ApiError(code, when (code) {
                404 -> "Ключ не найден"
                409 -> "Действие сейчас недоступно"
                429 -> "Слишком много запросов. Попробуйте позже"
                else -> "Сервис временно недоступен ($code)"
            })
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }
}

/** Текст ошибки, понятный человеку. */
fun Throwable.human(): String = when (this) {
    is ApiError -> message ?: "Ошибка сервиса"
    is IOException -> "Нет связи с сервисом. Проверьте интернет"
    else -> "Что-то пошло не так. Попробуйте ещё раз"
}
