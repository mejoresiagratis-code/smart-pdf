package com.mejoresiagratis.smartpdf.ai

import com.mejoresiagratis.smartpdf.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Un bloque de contenido para Claude. */
sealed interface Block {
    data class Text(val text: String) : Block
    data class Image(val mediaType: String, val b64: String) : Block
    data class Pdf(val b64: String) : Block
}

class ClaudeException(message: String) : Exception(message)

/**
 * Cliente del proxy `claude.php`. Una única puerta: tarea + sistema + contenido + esquema JSON.
 * El proxy fija el modelo y añade la clave; la respuesta llega como JSON validado contra el
 * esquema (salida estructurada), así que aquí no hay que «rescatar» JSON de un texto libre
 * como hacía la v1.
 */
class ClaudeProxy(private val settings: Settings) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val http = OkHttpClient.Builder()
        .dns(Ipv4PreferredDns())
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(260, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .callTimeout(300, TimeUnit.SECONDS)
        .build()

    private fun endpoint(): String {
        val base = settings.proxyUrl.trim().ifEmpty { Settings.DEFAULT_PROXY }
        return if (base.endsWith(".php")) base else base.trimEnd('/') + "/claude.php"
    }

    suspend fun call(task: String, system: String, content: List<Block>, schema: JsonObject): JsonObject =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("task", task)
                put("system", system)
                put("schema", schema)
                put("content", buildJsonArray {
                    for (b in content) add(when (b) {
                        is Block.Text -> buildJsonObject { put("type", "text"); put("text", b.text) }
                        is Block.Image -> buildJsonObject { put("type", "image"); put("media_type", b.mediaType); put("data", b.b64) }
                        is Block.Pdf -> buildJsonObject { put("type", "document"); put("data", b.b64) }
                    })
                })
            }
            val req = Request.Builder()
                .url(endpoint())
                .header("X-App-Token", settings.appToken)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val raw = try {
                http.newCall(req).execute().use { it.body?.string().orEmpty() }
            } catch (e: Exception) {
                throw ClaudeException("Sin conexión con el proxy: ${e.message ?: e.javaClass.simpleName}")
            }
            val resp = runCatching { json.parseToJsonElement(raw).jsonObject }
                .getOrElse { throw ClaudeException("El proxy no respondió JSON. ¿Está subido claude.php? (${raw.take(120)})") }
            val ok = resp["ok"]?.jsonPrimitive?.booleanOrNull == true
            if (!ok) throw ClaudeException(resp["error"]?.jsonPrimitive?.contentOrNull ?: "Error desconocido del proxy")
            val text = resp["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
            runCatching { json.parseToJsonElement(text).jsonObject }
                .getOrElse { throw ClaudeException("Claude devolvió un JSON no válido") }
        }

    /** Comprobación desde Ajustes. */
    suspend fun ping(): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(endpoint()).get().build()
        try {
            http.newCall(req).execute().use { r ->
                val t = r.body?.string().orEmpty()
                if (r.isSuccessful && t.contains("\"ok\":true")) "Conectado: $t".take(200)
                else "Respuesta ${r.code}: ${t.take(160)}"
            }
        } catch (e: Exception) {
            "Sin conexión: ${e.message}"
        }
    }
}

// ---- Ayudas para construir esquemas JSON (structured outputs exige additionalProperties:false) ----

internal fun obj(vararg props: Pair<String, JsonElement>): JsonObject = buildJsonObject {
    put("type", "object")
    put("properties", JsonObject(props.toMap()))
    put("required", JsonArray(props.map { kotlinx.serialization.json.JsonPrimitive(it.first) }))
    put("additionalProperties", false)
}

internal fun str(): JsonObject = buildJsonObject { put("type", "string") }
internal fun int(): JsonObject = buildJsonObject { put("type", "integer") }
internal fun bool(): JsonObject = buildJsonObject { put("type", "boolean") }
internal fun enumOf(vararg values: String): JsonObject = buildJsonObject {
    put("type", "string")
    put("enum", JsonArray(values.map { kotlinx.serialization.json.JsonPrimitive(it) }))
}
internal fun arr(items: JsonElement): JsonObject = buildJsonObject { put("type", "array"); put("items", items) }

internal fun JsonObject.s(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
internal fun JsonObject.i(key: String): Int = this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
internal fun JsonObject.b(key: String): Boolean = this[key]?.jsonPrimitive?.booleanOrNull == true
internal fun JsonObject.list(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
