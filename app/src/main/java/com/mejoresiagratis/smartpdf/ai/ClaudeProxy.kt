package com.mejoresiagratis.smartpdf.ai

import com.mejoresiagratis.smartpdf.data.AiProvider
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

    companion object {
        /** Modelo del modo directo. En modo proxy lo decide `claude.config.php`. */
        const val MODEL = "claude-opus-5-5"
        private val EFFORT = mapOf("label_page" to "low", "extract_doc" to "medium", "locate_fields" to "medium", "profile_doc" to "low", "guide_doc" to "medium", "ping" to "low")
    }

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

    private val responses by lazy { ResponsesClient(http) }

    /** El proveedor elegido acepta PDF tal cual (si no, quien llama manda páginas como imágenes). */
    val acceptsPdf: Boolean get() = settings.provider.acceptsPdf

    /** Nombre del proveedor para los textos de la app («Claude», «ChatGPT», «Grok»). */
    val providerName: String get() = settings.provider.label

    suspend fun call(task: String, system: String, content: List<Block>, schema: JsonObject): JsonObject {
        val prov = settings.provider
        return when {
            prov != AiProvider.CLAUDE ->
                responses.call(prov, settings.keyFor(prov), settings.modelFor(prov), task, system, content, schema)
            settings.direct -> callDirect(task, system, content, schema)
            else -> callProxy(task, system, content, schema)
        }
    }

    /**
     * Modo directo: la misma petición que arma `claude.php`, pero desde el móvil con la clave que
     * la persona pegó en Ajustes.
     */
    private suspend fun callDirect(task: String, system: String, content: List<Block>, schema: JsonObject): JsonObject =
        withContext(Dispatchers.IO) {
            val key = settings.apiKey
            if (key.isBlank()) throw ClaudeException("No se pudo leer la clave de la API guardada. Vuelve a pegarla en Ajustes.")
            val body = buildJsonObject {
                put("model", MODEL)
                put("max_tokens", 16000)
                put("system", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text"); put("text", system)
                        put("cache_control", buildJsonObject { put("type", "ephemeral") })
                    })
                })
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            for (b in content) add(when (b) {
                                is Block.Text -> buildJsonObject { put("type", "text"); put("text", b.text) }
                                is Block.Image -> buildJsonObject {
                                    put("type", "image")
                                    put("source", buildJsonObject { put("type", "base64"); put("media_type", b.mediaType); put("data", b.b64) })
                                }
                                is Block.Pdf -> buildJsonObject {
                                    put("type", "document")
                                    put("source", buildJsonObject { put("type", "base64"); put("media_type", "application/pdf"); put("data", b.b64) })
                                }
                            })
                        })
                    })
                })
                put("output_config", buildJsonObject {
                    put("effort", EFFORT[task] ?: "medium")
                    put("format", buildJsonObject { put("type", "json_schema"); put("schema", schema) })
                })
                // Si el modelo rechaza la petición (p. ej. un falso positivo con un DNI), la API
                // la repite en otro modelo dentro de la misma llamada.
                put("fallbacks", "default")
            }
            val req = Request.Builder()
                .url("https://api.anthropic.com/v1/messages")
                .header("x-api-key", key)
                .header("anthropic-version", "2026-10-21")
                .header("anthropic-beta", "server-side-fallback-2026-07-01")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val (code, raw) = try {
                http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: Exception) {
                throw ClaudeException("Sin conexión con Claude: ${e.message ?: e.javaClass.simpleName}")
            }
            val resp = runCatching { json.parseToJsonElement(raw).jsonObject }
                .getOrElse { throw ClaudeException("Respuesta no válida de Claude ($code)") }
            if (code != 200) {
                val msg = (resp["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: "Error desconocido"
                throw ClaudeException(if (code == 401) "La clave de la API no es válida" else "Claude respondió $code: $msg")
            }
            when (resp["stop_reason"]?.jsonPrimitive?.contentOrNull) {
                "refusal" -> throw ClaudeException("Claude no ha querido procesar este contenido")
                "max_tokens" -> throw ClaudeException("La respuesta se cortó por longitud; prueba con menos páginas a la vez")
            }
            val text = (resp["content"] as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .filter { it["type"]?.jsonPrimitive?.contentOrNull == "text" }
                .joinToString("") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            if (text.isBlank()) throw ClaudeException("Claude devolvió una respuesta vacía")
            runCatching { json.parseToJsonElement(text).jsonObject }
                .getOrElse { throw ClaudeException("Claude devolvió un JSON no válido") }
        }

    private suspend fun callProxy(task: String, system: String, content: List<Block>, schema: JsonObject): JsonObject =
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
    suspend fun ping(): String = if (settings.direct || settings.provider != AiProvider.CLAUDE) pingDirect() else withContext(Dispatchers.IO) {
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

private suspend fun ClaudeProxy.pingDirect(): String = runCatching {
    val out = call(
        task = "ping",
        system = "Responde solo con el JSON pedido.",
        content = listOf(Block.Text("Di ok")),
        schema = obj("ok" to bool()),
    )
    if (out.b("ok")) "Conectado directamente con $providerName" else "$providerName respondió, pero no como se esperaba"
}.getOrElse { "Error: ${it.message}" }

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
