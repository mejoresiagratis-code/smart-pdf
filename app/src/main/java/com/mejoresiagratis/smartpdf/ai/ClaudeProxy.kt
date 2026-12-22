package com.mejoresiagratis.smartpdf.ai

import com.mejoresiagratis.smartpdf.core.AiTime
import com.mejoresiagratis.smartpdf.core.Retry
import com.mejoresiagratis.smartpdf.data.AiProvider
import com.mejoresiagratis.smartpdf.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import okhttp3.Call
import okhttp3.EventListener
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

/** Lo que se apunta de una llamada para saber cuánto tarda. Nada de su contenido. */
internal class CallMeter(var model: String = "") {
    var bytes = 0L
    var tries = 0
    var tokensIn = 0
    var tokensOut = 0
    var fast = false
    /** Conectar y subir, sumando los reintentos. */
    var sendMs = 0L
}

/** Mira cuándo termina de salir la petición, para saber si se espera por la conexión o por la IA. */
private class UploadClock(private val meter: CallMeter) : EventListener() {
    private var start = 0L
    override fun callStart(call: Call) { start = System.nanoTime() }
    override fun requestBodyEnd(call: Call, byteCount: Long) { meter.sendMs += (System.nanoTime() - start) / 1_000_000 }
}

internal class Reply(val code: Int, val body: String)

/** Envía la petición y la repite solo si el servicio la rechazó sin atenderla ([Retry]). */
internal suspend fun OkHttpClient.send(req: Request, meter: CallMeter, retry: Boolean = true): Reply {
    meter.bytes = req.body?.contentLength() ?: 0L
    val client = newBuilder().eventListener(UploadClock(meter)).build()
    var tried = 0
    while (true) {
        tried++
        meter.tries++
        val (reply, after) = client.newCall(req).execute().use { Reply(it.code, it.body?.string().orEmpty()) to it.header("retry-after") }
        if (!retry) return reply
        val wait = Retry.waitMs(reply.code, after, reply.body, tried) ?: return reply
        delay(wait)
    }
}

/**
 * Cliente del proxy `claude.php`. Una única puerta: tarea + sistema + contenido + esquema JSON.
 * El proxy fija el modelo y añade la clave; la respuesta llega como JSON validado contra el
 * esquema (salida estructurada), así que aquí no hay que «rescatar» JSON de un texto libre
 * como hacía la v1.
 */
class ClaudeProxy(private val settings: Settings, private val onTime: (AiTime) -> Unit = {}) {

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

    /** [step]: con qué nombre se apunta lo que tarda, si no basta con [task]. */
    suspend fun call(task: String, system: String, content: List<Block>, schema: JsonObject, step: String = task): JsonObject = withContext(Dispatchers.IO) {
        val prov = settings.provider
        // Para la prueba de conexión nunca se paga la tarifa rápida.
        val fast = settings.fast && task != "ping"
        val meter = CallMeter()
        val start = System.nanoTime()
        var ok = false
        try {
            when {
                prov != AiProvider.CLAUDE -> {
                    meter.model = settings.modelFor(prov)
                    responses.call(prov, settings.keyFor(prov), meter.model, task, system, content, schema, fast, meter)
                }
                settings.direct -> { meter.model = MODEL; callDirect(task, system, content, schema, fast, meter) }
                else -> { meter.model = "servidor"; callProxy(task, system, content, schema, meter) }
            }.also { ok = true }
        } finally {
            onTime(AiTime(
                step = step, ms = (System.nanoTime() - start) / 1_000_000, model = meter.model, ok = ok,
                kb = (meter.bytes / 1024).toInt(), tokensIn = meter.tokensIn, tokensOut = meter.tokensOut,
                fast = meter.fast, tries = meter.tries, sendMs = meter.sendMs,
            ))
        }
    }

    /**
     * Modo directo: la misma petición que arma `claude.php`, pero desde el móvil con la clave que
     * la persona pegó en Ajustes.
     */
    private suspend fun callDirect(task: String, system: String, content: List<Block>, schema: JsonObject, fast: Boolean, meter: CallMeter): JsonObject =
        withContext(Dispatchers.IO) {
            val key = settings.apiKey
            if (key.isBlank()) throw ClaudeException("No se pudo leer la clave de la API guardada. Vuelve a pegarla en Ajustes.")
            fun request(quick: Boolean): Request {
                val body = buildJsonObject {
                    put("model", MODEL)
                    if (quick) put("speed", "fast")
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
                return Request.Builder()
                    .url("https://api.anthropic.com/v1/messages")
                    .header("x-api-key", key)
                    .header("anthropic-version", "2026-10-21")
                    .header("anthropic-beta", "server-side-fallback-2026-07-01")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
            }
            val reply = try {
                // La tarifa rápida tiene su propio límite y no todas las cuentas la tienen: si no se puede, a velocidad normal.
                val quick = if (fast) http.send(request(true), meter, retry = false) else null
                val refused = quick != null && (quick.code in setOf(403, 429, 503, 529) || (quick.code == 400 && "speed" in quick.body))
                if (quick == null || refused) http.send(request(false), meter) else quick
            } catch (e: Exception) {
                throw ClaudeException("Sin conexión con Claude: ${e.message ?: e.javaClass.simpleName}")
            }
            val code = reply.code
            val resp = runCatching { json.parseToJsonElement(reply.body).jsonObject }
                .getOrElse { throw ClaudeException("Respuesta no válida de Claude ($code)") }
            meter.readUsage(resp["usage"])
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

    private suspend fun callProxy(task: String, system: String, content: List<Block>, schema: JsonObject, meter: CallMeter): JsonObject =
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
                http.send(req, meter).body
            } catch (e: Exception) {
                throw ClaudeException("Sin conexión con el proxy: ${e.message ?: e.javaClass.simpleName}")
            }
            val resp = runCatching { json.parseToJsonElement(raw).jsonObject }
                .getOrElse { throw ClaudeException("El proxy no respondió JSON. ¿Está subido claude.php? (${raw.take(120)})") }
            meter.readUsage(resp["usage"])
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

/** Tokens de entrada (también los de caché) y de salida, que en las tres IA se llaman casi igual. */
internal fun CallMeter.readUsage(usage: JsonElement?) {
    val u = usage as? JsonObject ?: return
    tokensIn = u.i("input_tokens") + u.i("cache_read_input_tokens") + u.i("cache_creation_input_tokens")
    tokensOut = u.i("output_tokens")
    if (u.s("speed") == "fast") fast = true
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
