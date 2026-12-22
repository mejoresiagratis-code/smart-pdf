package com.mejoresiagratis.smartpdf.ai

import com.mejoresiagratis.smartpdf.data.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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

/**
 * ChatGPT (OpenAI) y Grok (xAI) por la API «Responses», que es la misma en los dos:
 * instrucciones + contenido + `text.format` con el esquema JSON estricto. Así el resto de la app
 * no sabe qué proveedor contesta: recibe el mismo JSON que con Claude.
 */
internal class ResponsesClient(private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun endpoint(p: AiProvider) = when (p) {
        AiProvider.OPENAI -> "https://api.openai.com/v1/responses"
        AiProvider.GROK -> "https://api.x.ai/v1/responses"
        AiProvider.CLAUDE -> error("Claude no usa este cliente")
    }

    suspend fun call(
        provider: AiProvider,
        key: String,
        model: String,
        task: String,
        system: String,
        content: List<Block>,
        schema: JsonObject,
        fast: Boolean,
        meter: CallMeter,
    ): JsonObject = withContext(Dispatchers.IO) {
        val name = provider.label
        if (key.isBlank()) throw ClaudeException("Falta la clave de $name. Pégala en Ajustes.")
        fun request(quick: Boolean): Request {
            val body = buildJsonObject {
                put("model", model)
                // La misma tarifa con distinto nombre en cada empresa.
                if (quick) put("service_tier", if (provider == AiProvider.OPENAI) "fast" else "priority")
                put("instructions", system)
                put("max_output_tokens", 16000)
                put("store", false)
                put("input", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            for (b in content) add(when (b) {
                                is Block.Text -> buildJsonObject { put("type", "input_text"); put("text", b.text) }
                                is Block.Image -> buildJsonObject {
                                    put("type", "input_image")
                                    put("image_url", "data:${b.mediaType};base64,${b.b64}")
                                    put("detail", "high")
                                }
                                is Block.Pdf -> buildJsonObject {
                                    put("type", "input_file")
                                    put("filename", "documento.pdf")
                                    put("file_data", "data:application/pdf;base64,${b.b64}")
                                }
                            })
                        })
                    })
                })
                put("text", buildJsonObject {
                    put("format", buildJsonObject {
                        put("type", "json_schema")
                        put("name", task)
                        put("strict", true)
                        put("schema", schema)
                    })
                })
            }
            return Request.Builder()
                .url(endpoint(provider))
                .header("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        }
        val reply = try {
            val first = http.send(request(fast), meter)
            // No todos los modelos tienen tarifa rápida: si no la hay, a velocidad normal.
            if (fast && first.code == 400 && "service_tier" in first.body) http.send(request(false), meter) else first
        } catch (e: Exception) {
            throw ClaudeException("Sin conexión con $name: ${e.message ?: e.javaClass.simpleName}")
        }
        val code = reply.code
        val resp = runCatching { json.parseToJsonElement(reply.body).jsonObject }
            .getOrElse { throw ClaudeException("Respuesta no válida de $name ($code)") }
        meter.readUsage(resp["usage"])
        meter.fast = resp.s("service_tier") in setOf("fast", "priority")
        if (code != 200) {
            val err = resp["error"]
            val msg = (err as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                ?: runCatching { err?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "Error desconocido"
            throw ClaudeException(
                when (code) {
                    401, 403 -> "La clave de $name no es válida"
                    404 -> "$name no reconoce el modelo «$model». Cámbialo en Ajustes."
                    else -> "$name respondió $code: $msg"
                }
            )
        }
        if (resp["status"]?.jsonPrimitive?.contentOrNull == "incomplete") {
            throw ClaudeException("La respuesta de $name se cortó; prueba con menos páginas a la vez")
        }
        val parts = (resp["output"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .filter { it["type"]?.jsonPrimitive?.contentOrNull == "message" }
            .flatMap { (it["content"] as? JsonArray).orEmpty().mapNotNull { c -> c as? JsonObject } }
        if (parts.any { it["type"]?.jsonPrimitive?.contentOrNull == "refusal" }) {
            throw ClaudeException("$name no ha querido procesar este contenido")
        }
        val text = parts.filter { it["type"]?.jsonPrimitive?.contentOrNull == "output_text" }
            .joinToString("") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
        if (text.isBlank()) throw ClaudeException("$name devolvió una respuesta vacía")
        runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw ClaudeException("$name devolvió un JSON no válido") }
    }
}
