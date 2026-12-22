package com.mejoresiagratis.smartpdf.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.mejoresiagratis.smartpdf.BuildConfig
import com.mejoresiagratis.smartpdf.core.AiTime
import com.mejoresiagratis.smartpdf.core.AiTimes
import com.mejoresiagratis.smartpdf.core.FormSchema
import com.mejoresiagratis.smartpdf.core.Session
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Proveedores de IA. Claude es el de siempre; ChatGPT y Grok usan la API «Responses», que es
 * casi igual en OpenAI y xAI. Cada uno con su clave, cifrada en el móvil.
 */
enum class AiProvider(
    val id: String,
    val label: String,
    val company: String,
    val keyPref: String,
    val keyHint: String,
    val defaultModel: String,
    /** Acepta el PDF tal cual; si no, se le mandan las páginas como imágenes. */
    val acceptsPdf: Boolean,
    /** Página oficial donde se crea la clave, según la documentación de cada empresa. */
    val keyUrl: String,
    /** Cuánto más cuesta la respuesta rápida, según sus páginas de precios (22-12-2026). */
    val fastPrice: String,
) {
    CLAUDE("claude", "Claude", "Anthropic", "api_key_enc", "sk-ant-…", "claude-opus-5-5", true, "https://platform.claude.com/keys/api-keys", "el doble"),
    OPENAI("openai", "ChatGPT", "OpenAI", "openai_key_enc", "sk-…", "gpt-5.5", true, "https://platform.openai.com/api-keys", "unas 2,5 veces con GPT-5.5"),
    GROK("xai", "Grok", "xAI", "xai_key_enc", "xai-…", "grok-4.7", false, "https://console.x.ai/team/default/api-keys", "el doble");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: CLAUDE
    }
}

/** Cómo quiere trabajar la persona. UNSET: aún no ha elegido (primera entrada). */
enum class AiMode { UNSET, AI, MANUAL }

/** Ajustes sencillos de la app. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("smartpdf", Context.MODE_PRIVATE)

    var proxyUrl: String
        get() = p.getString("proxy_url", "") ?: ""
        set(v) = p.edit().putString("proxy_url", v.trim()).apply()

    var appToken: String
        get() = p.getString("app_token", "") ?: ""
        set(v) = p.edit().putString("app_token", v.trim()).apply()

    /** Proveedor de IA elegido en Ajustes. Claude por defecto. */
    var provider: AiProvider
        get() = AiProvider.of(p.getString("provider", null))
        set(v) = p.edit().putString("provider", v.id).apply()

    fun keyFor(prov: AiProvider): String =
        p.getString(prov.keyPref, null)?.let { KeyVault.decrypt(it) } ?: ""

    fun setKey(prov: AiProvider, v: String) {
        val t = v.trim()
        if (t.isEmpty()) p.edit().remove(prov.keyPref).apply()
        else p.edit().putString(prov.keyPref, KeyVault.encrypt(t)).apply()
    }

    fun hasKey(prov: AiProvider) = p.contains(prov.keyPref)

    /** Hay con qué llamar a la IA elegida: su clave o, con Claude, un servidor propio configurado. */
    val aiConfigured: Boolean
        get() = hasKey(provider) || (provider == AiProvider.CLAUDE && (proxyUrl.isNotBlank() || appToken.isNotBlank()))

    /** Quien ya tenía la IA configurada en una versión anterior no vuelve a elegir. */
    var aiMode: AiMode
        get() = AiMode.entries.firstOrNull { it.name == p.getString("ai_mode", null) }
            ?: if (aiConfigured) AiMode.AI else AiMode.UNSET
        set(v) = p.edit().putString("ai_mode", v.name).apply()

    /** La app puede usar la IA. Si es false, no se envía nada a ninguna parte. */
    val aiOn: Boolean get() = aiMode == AiMode.AI && aiConfigured

    /** Modelo de ChatGPT o Grok; se puede cambiar en Ajustes cuando salen modelos nuevos. */
    fun modelFor(prov: AiProvider): String =
        if (prov == AiProvider.CLAUDE) prov.defaultModel
        else p.getString("model_" + prov.id, null)?.takeIf { it.isNotBlank() } ?: prov.defaultModel

    fun setModel(prov: AiProvider, v: String) = p.edit().putString("model_" + prov.id, v.trim()).apply()

    /**
     * La persona ya aceptó el aviso de privacidad para el proveedor elegido. Al cambiar de
     * proveedor se vuelve a preguntar, porque los datos van a otra empresa.
     */
    var consentAccepted: Boolean
        get() = p.getString("consent_for", null)?.let { it == provider.id }
            ?: (p.getBoolean("consent", false) && provider == AiProvider.CLAUDE)
        set(v) = p.edit().putString("consent_for", if (v) provider.id else "").apply()

    /**
     * Pedir la tarifa rápida: el mismo modelo contesta antes, pero cobra más. Apagada por defecto. Se
     * acepta para una IA concreta: al cambiar a otra vuelve a estar apagada, porque el precio es otro.
     */
    var fast: Boolean
        get() = p.getString("fast_for", null) == provider.id
        set(v) = p.edit().putString("fast_for", if (v) provider.id else "").apply()

    /**
     * Clave de la API de Anthropic para el modo directo (sin servidor). Se guarda cifrada con el
     * Keystore. Vacía = se usa el proxy.
     */
    var apiKey: String
        get() = keyFor(AiProvider.CLAUDE)
        set(v) = setKey(AiProvider.CLAUDE, v)

    /** Claude sin servidor (hay clave guardada). ChatGPT y Grok siempre van directos. */
    val direct: Boolean get() = hasKey(AiProvider.CLAUDE)

    var auditPage: Boolean
        get() = p.getBoolean("audit_page", false)
        set(v) = p.edit().putBoolean("audit_page", v).apply()

    /** Ya se mostró la guía de bienvenida (primer arranque). */
    var onboardingSeen: Boolean
        get() = p.getBoolean("onboarding_seen", false)
        set(v) = p.edit().putBoolean("onboarding_seen", v).apply()

    companion object {
        val DEFAULT_PROXY: String = BuildConfig.PROXY_BASE_URL
    }
}

/**
 * Todo en almacenamiento privado de la app. Cada trámite vive en su carpeta:
 *   sessions/<id>/session.json   estado completo (se guarda tras cada cambio)
 *   sessions/<id>/form.pdf       copia del PDF original
 *   sessions/<id>/docs/…         copias de los documentos aportados
 *
 * Se copian los ficheros en lugar de guardar el `content://`: el permiso de lectura de un
 * `content://` caduca cuando Android mata la app (lección de la v1).
 */
class Storage(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val root get() = File(context.filesDir, "sessions").apply { mkdirs() }
    private val schemaDir get() = File(context.filesDir, "schemas").apply { mkdirs() }
    val outputDir get() = File(context.filesDir, "output").apply { mkdirs() }
    val signatureFile get() = File(context.filesDir, "firma.png")
    val initialsFile get() = File(context.filesDir, "iniciales.png")

    fun sessionDir(id: String) = File(root, id).apply { mkdirs() }

    fun save(s: Session) {
        val f = File(sessionDir(s.id), "session.json")
        val tmp = File(f.parentFile, "session.json.tmp")
        tmp.writeText(json.encodeToString(Session.serializer(), s))
        tmp.renameTo(f)
    }

    fun load(id: String): Session? = runCatching {
        json.decodeFromString(Session.serializer(), File(File(root, id), "session.json").readText())
    }.getOrNull()

    /** Trámites guardados, del más reciente al más antiguo. */
    fun list(): List<Session> = (root.listFiles() ?: emptyArray())
        .mapNotNull { d -> load(d.name) }
        .sortedByDescending { it.createdAt }

    fun delete(id: String) { File(root, id).deleteRecursively() }

    /** Copia un `content://` dentro de la carpeta del trámite y devuelve el fichero y su nombre. */
    fun copyIn(uri: Uri, dir: File, fallbackName: String): Pair<File, String> {
        val name = displayName(uri) ?: fallbackName
        dir.mkdirs()
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val target = File(dir, "${System.currentTimeMillis()}_$safe")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: error("No se pudo abrir el fichero")
        return target to name
    }

    fun mimeOf(uri: Uri, name: String): String {
        context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }?.let { return it }
        return when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            else -> "image/jpeg"
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }
    }.getOrNull()

    // --- Cuánto tarda la IA. Solo en el móvil y sin nada de los documentos ([AiTime]). ---

    private val timesFile get() = File(context.filesDir, "tiempos.json")

    fun times(): List<AiTime> = synchronized(this) {
        runCatching { json.decodeFromString(ListSerializer(AiTime.serializer()), timesFile.readText()) }.getOrDefault(emptyList())
    }

    fun addTime(t: AiTime) = synchronized(this) {
        val stamped = t.copy(at = System.currentTimeMillis(), version = BuildConfig.VERSION_NAME)
        runCatching { timesFile.writeText(json.encodeToString(ListSerializer(AiTime.serializer()), (times() + stamped).takeLast(AiTimes.MAX))) }
        Unit
    }

    fun clearTimes() = synchronized(this) { timesFile.delete(); Unit }

    // --- Esquemas ya etiquetados, por huella del PDF: subir el mismo formulario otra vez no
    //     vuelve a gastar en etiquetado y conserva lo que la persona corrigió. ---

    fun saveSchema(schema: FormSchema) {
        File(schemaDir, "${schema.pdfHash}.json").writeText(json.encodeToString(FormSchema.serializer(), schema))
    }

    fun loadSchema(hash: String): FormSchema? = runCatching {
        json.decodeFromString(FormSchema.serializer(), File(schemaDir, "$hash.json").readText())
    }.getOrNull()
}
